package br.com.rotina.desktop.sqlite;

import br.com.rotina.core.persistencia.BaseSqlite;
import br.com.rotina.core.persistencia.Sql;
import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.function.Function;

/** Uma conexão por janela, confinada ao executor do aplicativo. */
public final class Banco extends BaseSqlite implements AutoCloseable {
    private final Connection conexao;
    private final Map<String, PreparedStatement> cache = new HashMap<>();
    private int alteracoesRevertidas;

    public Banco(Path arquivo) throws IOException, SQLException {
        Files.createDirectories(arquivo.toAbsolutePath().getParent());
        conexao = DriverManager.getConnection("jdbc:sqlite:" + arquivo.toAbsolutePath());
        try (Statement st = conexao.createStatement()) {
            st.execute("PRAGMA busy_timeout=3500");
            st.execute("PRAGMA foreign_keys=ON");
            try (ResultSet modo = st.executeQuery("PRAGMA journal_mode=WAL")) {
                if (!modo.next() || !"wal".equalsIgnoreCase(modo.getString(1)))
                    throw new SQLException("WAL");
            }
            int versao = inteiro("PRAGMA user_version");
            if (versao != Sql.VERSAO) transacao(s -> {
                for (String sql : Sql.migracoes(inteiro("PRAGMA user_version"), Sql.VERSAO)) executar(sql);
                if (!ler("PRAGMA foreign_key_check", r -> r.getString(1)).isEmpty())
                    throw new IllegalStateException("INTEGRIDADE");
                executar("PRAGMA user_version=" + Sql.VERSAO);
                return null;
            });
        } catch (SQLException | RuntimeException ex) {
            conexao.close();
            throw ex;
        }
    }

    @Override public void close() throws SQLException {
        try {
            for (PreparedStatement ps : cache.values()) ps.close();
        } finally {
            conexao.close();
        }
    }

    @Override public <T> T transacao(Function<Sessao, T> operacao) {
        try (Statement st = conexao.createStatement()) {
            st.execute("BEGIN IMMEDIATE");
            int antes = inteiro("SELECT total_changes()");
            try {
                T valor = operacao.apply(this);
                st.execute("COMMIT");
                return valor;
            } catch (RuntimeException | Error | SQLException falha) {
                try {
                    st.execute("ROLLBACK");
                    // O SQLite inclui até as linhas revertidas em total_changes().
                    alteracoesRevertidas += inteiro("SELECT total_changes()") - antes;
                } catch (SQLException | RuntimeException reversao) { falha.addSuppressed(reversao); }
                throw falha;
            }
        } catch (SQLException ex) {
            throw erro(ex);
        }
    }

    private static RuntimeException erro(SQLException ex) {
        for (String codigo : List.of("SOBREPOSICAO", "INICIO_SEMANAL_INVALIDO", "COTA_EXCEDIDA", "DATA_INVALIDA"))
            if (ex.getMessage().contains(codigo)) return new IllegalArgumentException(codigo, ex);
        return new IllegalStateException("BANCO", ex);
    }

    private PreparedStatement preparar(String sql, Object... args) throws SQLException {
        PreparedStatement ps = cache.get(sql);
        if (ps == null) {
            ps = conexao.prepareStatement(sql);
            cache.put(sql, ps);
        }
        ps.clearParameters();
        for (int i = 0; i < args.length; i++) {
            Object v = args[i];
            if (v instanceof java.time.temporal.TemporalAccessor || v instanceof ZoneId || v instanceof Enum<?>)
                v = v.toString();
            if (v instanceof Boolean b) v = b ? 1 : 0;
            ps.setObject(i + 1, v);
        }
        return ps;
    }

    private static final class RegistroJdbc implements Registro {
        private final ResultSet cursor;
        RegistroJdbc(ResultSet cursor) { this.cursor = cursor; }
        @Override public String getString(int coluna) {
            try { return cursor.getString(coluna); } catch (SQLException e) { throw erro(e); }
        }
        @Override public int getInt(int coluna) {
            try { return cursor.getInt(coluna); } catch (SQLException e) { throw erro(e); }
        }
        @Override public long getLong(int coluna) {
            try { return cursor.getLong(coluna); } catch (SQLException e) { throw erro(e); }
        }
    }

    @Override protected <T> List<T> ler(String sql, Linha<T> funcao, Object... args) {
        try (ResultSet r = preparar(sql, args).executeQuery()) {
            List<T> lista = new ArrayList<>();
            Registro linha = new RegistroJdbc(r);
            while (r.next()) lista.add(funcao.mapear(linha));
            return lista;
        } catch (SQLException ex) { throw erro(ex); }
    }

    private int inteiro(String sql) { return ler(sql, r -> r.getInt(1)).get(0); }

    @Override protected void executar(String sql, Object... args) {
        try { preparar(sql, args).execute(); } catch (SQLException ex) { throw erro(ex); }
    }

    @Override protected long ultimoId() {
        return ler("SELECT last_insert_rowid()", r -> r.getLong(1)).get(0);
    }

    @Override public long revisao() {
        int locais = inteiro("SELECT total_changes()") - alteracoesRevertidas;
        return ((long) inteiro("PRAGMA data_version") << 32) | Integer.toUnsignedLong(locais);
    }
}
