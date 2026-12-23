package br.com.rotina.android.sqlite;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import br.com.rotina.core.persistencia.BaseSqlite;
import br.com.rotina.core.persistencia.Sql;
import java.util.*;
import java.util.function.Function;
import java.util.concurrent.atomic.AtomicInteger;

/** O executor do aplicativo é o único proprietário da conexão e dos statements. */
public final class Banco extends BaseSqlite {
    private final SQLiteOpenHelper abertura;
    private final SQLiteDatabase db;
    private final boolean temporario;
    private final Map<String, SQLiteStatement> comandos = new HashMap<>();
    private long ultimo;
    private int alteracoes;
    private int versao;
    private static final AtomicInteger REVISAO_LOCAL = new AtomicInteger();

    public Banco(Context contexto, String nome) {
        temporario = false;
        abertura = new SQLiteOpenHelper(contexto.getApplicationContext(), nome, null, Sql.VERSAO) {
            @Override public void onConfigure(SQLiteDatabase banco) {
                banco.setForeignKeyConstraintsEnabled(true);
            }
            @Override public void onCreate(SQLiteDatabase banco) {
                onUpgrade(banco, 0, Sql.VERSAO);
            }
            @Override public void onUpgrade(SQLiteDatabase banco, int de, int ate) {
                // SQLiteOpenHelper já envolve a migração e user_version na mesma transação.
                for (String sql : Sql.migracoes(de, ate)) banco.execSQL(sql);
                try (Cursor c = banco.rawQuery("PRAGMA foreign_key_check", null)) {
                    if (c.moveToFirst()) throw new IllegalStateException("INTEGRIDADE");
                }
            }
            @Override public void onDowngrade(SQLiteDatabase banco, int de, int ate) {
                throw new IllegalStateException("VERSAO_INCOMPATIVEL");
            }
        };
        abertura.setWriteAheadLoggingEnabled(true);
        db = abertura.getWritableDatabase();
    }

    private Banco(String caminho, boolean leitura) {
        abertura = null;
        temporario = true;
        int modo = leitura ? SQLiteDatabase.OPEN_READONLY : SQLiteDatabase.CREATE_IF_NECESSARY;
        db = SQLiteDatabase.openDatabase(caminho, null, modo | SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                banco -> { throw new IllegalStateException("BACKUP_INVALIDO"); });
        try {
            if (leitura) return;
            db.setForeignKeyConstraintsEnabled(true);
            db.beginTransaction();
            try {
                for (String sql : Sql.migracoes(0, Sql.VERSAO)) db.execSQL(sql);
                db.setVersion(Sql.VERSAO);
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        } catch (RuntimeException e) {
            db.close();
            throw e;
        }
    }

    @Override protected Banco abrirCopia(java.nio.file.Path caminho, boolean leitura) {
        return new Banco(caminho.toString(), leitura);
    }

    @Override public void close() {
        for (SQLiteStatement st : comandos.values()) st.close();
        comandos.clear();
        if (abertura != null) abertura.close();
        else db.close();
    }

    @Override public <T> T transacao(Function<Sessao, T> operacao) {
        db.beginTransactionNonExclusive();
        int antes = REVISAO_LOCAL.get();
        alteracoes = antes;
        boolean sucesso = false;
        try {
            // A conexão primária detecta gravações externas. Motores antigos sem
            // data_version ainda têm a revisão compartilhada do processo.
            try (Cursor c = db.rawQuery("PRAGMA data_version", null)) {
                versao = c.moveToFirst() ? c.getInt(0) : 0;
            }
            T valor = operacao.apply(this);
            db.setTransactionSuccessful();
            sucesso = true;
            return valor;
        } catch (RuntimeException | Error e) {
            alteracoes = antes;
            throw e;
        } finally {
            db.endTransaction();
            if (!temporario && sucesso && alteracoes != antes) REVISAO_LOCAL.set(alteracoes);
        }
    }

    @Override public long revisao() {
        return ((long) versao << 32) | (alteracoes & 0xffffffffL);
    }

    @Override protected long ultimoId() { return ultimo; }

    @Override protected void executar(String sql, Object... argumentos) {
        SQLiteStatement st = comandos.computeIfAbsent(sql, db::compileStatement);
        st.clearBindings();
        for (int i = 0; i < argumentos.length; i++) {
            Object valor = argumentos[i];
            if (valor == null) st.bindNull(i + 1);
            else if (valor instanceof Boolean) st.bindLong(i + 1, (boolean) valor ? 1 : 0);
            else if (valor instanceof Number) st.bindLong(i + 1, ((Number) valor).longValue());
            else st.bindString(i + 1, valor.toString());
        }
        try {
            if (sql.startsWith("INSERT")) ultimo = st.executeInsert();
            else st.executeUpdateDelete();
            alteracoes++;
        } catch (SQLiteException e) {
            for (String codigo : new String[]{"SOBREPOSICAO", "INICIO_SEMANAL_INVALIDO", "COTA_EXCEDIDA", "DATA_INVALIDA"})
                if (String.valueOf(e.getMessage()).contains(codigo)) throw new IllegalArgumentException(codigo, e);
            throw new IllegalStateException("BANCO", e);
        }
    }

    @Override protected <T> List<T> ler(String sql, Linha<T> funcao, Object... argumentos) {
        String[] parametros = new String[argumentos.length];
        for (int i = 0; i < argumentos.length; i++) parametros[i] = argumentos[i].toString();
        try (Cursor c = db.rawQuery(sql, parametros)) {
            Registro linha = new Registro() {
                @Override public String getString(int i) { return c.getString(i - 1); }
                @Override public int getInt(int i) { return c.getInt(i - 1); }
                @Override public long getLong(int i) { return c.getLong(i - 1); }
            };
            List<T> dados = new ArrayList<>(c.getCount());
            while (c.moveToNext()) dados.add(funcao.mapear(linha));
            return dados;
        }
    }
}
