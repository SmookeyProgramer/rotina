package br.com.rotina.core.persistencia;

import br.com.rotina.core.aplicacao.Agenda;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Periodo;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;

/** Cópia lógica entre arquivos SQLite. O banco ativo nunca é renomeado ou desconectado. */
public final class Backup {
    private static final long LIMITE = 64L * 1024 * 1024;
    private static final List<String> TABELAS = Arrays.asList("configuracoes", "categorias", "organogramas",
            "itens_organograma", "compromissos_fixos", "excecoes_fixas", "blocos", "realizado_diario",
            "faixas_livres", "anotacoes", "tarefas", "repeticoes_fixas");
    private final BaseSqlite local;
    private final Path pasta;

    public Backup(BaseSqlite local, Path pastaPrivada) {
        this.local = local;
        this.pasta = pastaPrivada;
    }

    public static final class Previa {
        private final byte[] identidade;
        private final long revisao;
        private final Map<String, Integer> totais;

        private Previa(byte[] identidade, long revisao, Map<String, Integer> totais) {
            this.identidade = identidade;
            this.revisao = revisao;
            this.totais = Collections.unmodifiableMap(totais);
        }

        public int total(String tabela) { return totais.get(tabela); }
        public Object[] resumo() {
            return new Object[]{total("categorias"), total("organogramas"), total("compromissos_fixos"),
                    total("blocos"), total("realizado_diario"), total("anotacoes"), total("tarefas")};
        }
    }

    /** Gera um arquivo independente e sem páginas de registros já excluídos. */
    public void exportar(OutputStream saida) throws IOException {
        try (Temporario temp = new Temporario()) {
            try (BaseSqlite copia = local.abrirCopia(temp.arquivo, false)) {
                local.transacao(s -> copiar(local, copia, null));
            }
            exigir(Files.size(temp.arquivo) <= LIMITE);
            try (BaseSqlite pronta = local.abrirCopia(temp.arquivo, true)) {
                verificar(pronta, local);
            }
            Files.copy(temp.arquivo, saida);
        }
    }

    /** Testa todas as inserções num banco vazio antes de oferecer a confirmação. */
    public Previa examinar(InputStream entrada) throws IOException {
        try (Temporario temp = new Temporario(); Temporario teste = new Temporario()) {
            byte[] identidade = temp.receber(entrada);
            try (BaseSqlite origem = local.abrirCopia(temp.arquivo, true);
                 BaseSqlite destino = local.abrirCopia(teste.arquivo, false)) {
                verificar(origem, destino);
                Map<String, Integer> totais = copiar(origem, destino, null);
                return new Previa(identidade, local.transacao(s -> local.revisao()), totais);
            }
        } catch (RuntimeException ex) { throw new IllegalArgumentException("BACKUP_INVALIDO", ex); }
    }

    /** O arquivo e o banco devem permanecer os mesmos entre a prévia e a decisão. */
    public void restaurar(InputStream entrada, Previa previa) throws IOException {
        Objects.requireNonNull(previa);
        try (Temporario temp = new Temporario()) {
            if (!Arrays.equals(temp.receber(entrada), previa.identidade))
                throw new IllegalArgumentException("BACKUP_MUDOU");
            try (BaseSqlite origem = local.abrirCopia(temp.arquivo, true)) {
                copiar(origem, local, previa);
            }
        }
    }

    private static void exigir(boolean condicao) {
        if (!condicao) throw new IllegalArgumentException("BACKUP_INVALIDO");
    }

    private static List<String> esquema(BaseSqlite banco) {
        return banco.ler("SELECT type, name, tbl_name, sql FROM sqlite_master ORDER BY type, name",
                r -> r.getString(1) + "|" + r.getString(2) + "|" + r.getString(3) + "|" + r.getString(4));
    }

    private static int versao(BaseSqlite banco) {
        return banco.ler("PRAGMA user_version", r -> r.getInt(1)).get(0);
    }

    private static boolean ausente(String tabela, int formato) {
        return (formato < 2 && tabela.equals("tarefas")) || (formato < 3 && tabela.equals("repeticoes_fixas"));
    }

    private static void verificar(BaseSqlite origem, BaseSqlite modelo) {
        int formato = versao(origem);
        exigir(formato >= 1 && formato <= Sql.VERSAO);
        List<String> esperado = esquema(modelo);
        // Valida também os esquemas anteriores sem executar SQL do arquivo externo.
        esperado.removeIf(s -> ausente(s.split("\\|", 4)[2], formato));
        // O SQLite nativo pode criar sua tabela de localidade no banco principal.
        esperado.removeIf(s -> s.startsWith("table|android_metadata|android_metadata|"));
        exigir(esquema(origem).equals(esperado));
        integridade(origem);
    }

    private static void integridade(BaseSqlite banco) {
        exigir(banco.ler("PRAGMA integrity_check(1)", r -> r.getString(1)).equals(Collections.singletonList("ok")));
        exigir(banco.ler("PRAGMA foreign_key_check", r -> r.getString(1)).isEmpty());
    }

    private static Map<String, Integer> copiar(BaseSqlite origem, BaseSqlite destino, Previa previa) {
        return destino.transacao(s -> {
            if (previa != null) destino.conferir(previa.revisao);
            for (int i = TABELAS.size() - 1; i >= 0; i--)
                destino.executar("DELETE FROM " + TABELAS.get(i));
            Map<String, Integer> totais = new LinkedHashMap<>();
            int formato = versao(origem);
            for (String tabela : TABELAS) {
                int linhas = ausente(tabela, formato) ? 0 : copiarTabela(origem, destino, tabela);
                exigir(linhas == destino.ler("SELECT count(*) FROM " + tabela, r -> r.getInt(1)).get(0));
                totais.put(tabela, linhas);
            }
            exigir(totais.get("configuracoes") == 1);
            if (previa != null) exigir(previa.totais.equals(totais));
            integridade(destino);
            destino.config();
            destino.categorias();
            List<Compromisso> series = destino.series();
            for (Compromisso serie : series) Agenda.validarSerie(serie, series);
            return totais;
        });
    }

    private static final class Coluna {
        final String nome;
        final boolean numero;
        Coluna(BaseSqlite.Registro r) {
            nome = r.getString(2);
            numero = "INTEGER".equals(r.getString(3));
        }
        Object valor(BaseSqlite.Registro r, int posicao) {
            String tipo = r.getString(2 * posicao + 2);
            if ("null".equals(tipo)) return null;
            exigir(tipo.equals(numero ? "integer" : "text"));
            if (numero) {
                long n = r.getLong(2 * posicao + 1);
                if ("id".equals(nome)) exigir(n > 0 && n < BaseSqlite.NOVO);
                if ("minutos".equals(nome)) exigir(n <= Integer.MAX_VALUE);
                return n;
            }
            String texto = r.getString(2 * posicao + 1);
            exigir(texto.indexOf(0) < 0);
            switch (nome) {
                case "inicio": case "vigente_desde": case "vigente_ate": case "data_ocorrencia":
                case "data_inicio": case "dia": case "referencia":
                    LocalDate.parse(texto);
                    break;
                default: break;
            }
            return texto;
        }
    }

    private static int copiarTabela(BaseSqlite origem, BaseSqlite destino, String tabela) {
        // Identificadores exclusivamente do esquema local. Cada valor é um parâmetro.
        List<Coluna> colunas = destino.ler("PRAGMA table_info(" + tabela + ")", Coluna::new);
        List<String> campos = new ArrayList<>();
        for (Coluna c : colunas) campos.add(c.nome + ",typeof(" + c.nome + ")");
        String consulta = "SELECT " + String.join(",", campos) + " FROM " + tabela;
        String inserir = "INSERT INTO " + tabela + " VALUES (" +
                String.join(",", Collections.nCopies(colunas.size(), "?")) + ")";
        int primeiro = "organogramas".equals(tabela) ? destino.config().primeiroDia.getValue() : 0;
        int linhas = origem.ler(consulta, r -> {
            Object[] valores = new Object[colunas.size()];
            for (int i = 0; i < valores.length; i++) valores[i] = colunas.get(i).valor(r, i);
            if ("organogramas".equals(tabela) && "SEMANA".equals(valores[1])) {
                // Semanas antigas conservam o primeiro dia vigente quando foram criadas.
                mudarSemana(destino, LocalDate.parse((String) valores[2]).getDayOfWeek().getValue());
            }
            if ("realizado_diario".equals(tabela)) validarParcela(valores);
            if ("tarefas".equals(tabela)) {
                Periodo p = new Periodo(Periodo.Tipo.valueOf((String) valores[1]), LocalDate.parse((String) valores[2]));
                exigir(valores[8] == null || (Long) valores[8] <= p.minutos());
                exigir(!((String) valores[5]).trim().isEmpty());
            }
            destino.executar(inserir, valores);
            return Boolean.TRUE;
        }).size();
        if ("organogramas".equals(tabela)) mudarSemana(destino, primeiro);
        return linhas;
    }

    private static void mudarSemana(BaseSqlite destino, int dia) {
        destino.executar("UPDATE configuracoes SET primeiro_dia_semana=? WHERE id=1", dia);
    }

    private static void validarParcela(Object[] v) {
        boolean real = v[3] != null;
        new Realizado.Parcela(LocalDate.parse((String) v[1]), ((Long) v[2]).intValue(),
                real ? OffsetDateTime.parse((String) v[3]) : null,
                real ? OffsetDateTime.parse((String) v[4]) : null, real ? ZoneId.of((String) v[5]) : null);
    }

    private final class Temporario implements Closeable {
        final Path arquivo;
        Temporario() throws IOException {
            arquivo = Files.createTempFile(pasta, "rotina-", ".db");
        }

        byte[] receber(InputStream entrada) throws IOException {
            MessageDigest hash;
            try { hash = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
            byte[] bloco = new byte[32768];
            long total = 0;
            try (OutputStream out = Files.newOutputStream(arquivo)) {
                int n;
                while ((n = entrada.read(bloco)) != -1) {
                    total += n;
                    exigir(total <= LIMITE);
                    hash.update(bloco, 0, n);
                    out.write(bloco, 0, n);
                }
            }
            try (DataInputStream in = new DataInputStream(Files.newInputStream(arquivo))) {
                exigir(total >= 512 && "SQLite format 3\0".equals(lerCabecalho(in)));
            }
            return hash.digest();
        }

        private String lerCabecalho(DataInputStream in) throws IOException {
            byte[] assinatura = new byte[16];
            in.readFully(assinatura);
            return new String(assinatura, java.nio.charset.StandardCharsets.US_ASCII);
        }

        @Override public void close() throws IOException {
            for (String sufixo : new String[]{"-journal", "-wal", "-shm", ""})
                Files.deleteIfExists(arquivo.resolveSibling(arquivo.getFileName() + sufixo));
        }
    }
}
