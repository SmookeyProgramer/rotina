package br.com.rotina.desktop.sqlite;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.persistencia.Sql;
import br.com.rotina.core.portas.Repositorio;
import br.com.rotina.core.tempo.*;
import br.com.rotina.core.validacao.Regras;

import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import static br.com.rotina.core.persistencia.Sql.Consulta.*;
import static br.com.rotina.core.persistencia.Sql.Gravacao.*;

/** Uma conexão por janela, confinada ao executor do aplicativo. */
public final class Banco implements Repositorio, Repositorio.Sessao, AutoCloseable {
    public static final long NOVO = Long.MAX_VALUE;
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

    @FunctionalInterface private interface Linha<T> {
        T mapear(ResultSet r) throws SQLException;
    }

    private <T> List<T> ler(String sql, Linha<T> funcao, Object... args) {
        try (ResultSet r = preparar(sql, args).executeQuery()) {
            List<T> lista = new ArrayList<>();
            while (r.next()) lista.add(funcao.mapear(r));
            return lista;
        } catch (SQLException ex) { throw erro(ex); }
    }

    private int inteiro(String sql) { return ler(sql, r -> r.getInt(1)).get(0); }

    private void executar(String sql, Object... args) {
        try { preparar(sql, args).execute(); } catch (SQLException ex) { throw erro(ex); }
    }

    private void gravar(Sql.Gravacao comando, Object... args) { executar(comando.sql(), args); }

    private long ultimoId() {
        return ler("SELECT last_insert_rowid()", r -> r.getLong(1)).get(0);
    }

    @Override public long revisao() {
        int locais = inteiro("SELECT total_changes()") - alteracoesRevertidas;
        return ((long) inteiro("PRAGMA data_version") << 32) | Integer.toUnsignedLong(locais);
    }

    public void conferir(long esperada) {
        if (revisao() != esperada) throw new IllegalStateException("PROPOSTA_DESATUALIZADA");
    }

    public Configuracao config() {
        return ler(CONFIGURACAO.sql, r -> new Configuracao(r.getInt(1), DayOfWeek.of(r.getInt(2)))).get(0);
    }

    @Override public void salvarConfiguracao(Configuracao c) {
        gravar(CONFIGURAR, c.passo, c.primeiroDia.getValue());
    }

    @Override public String anotacao(LocalDate dia) {
        return ler(ANOTACOES.sql, r -> r.getString(2), dia, dia.plusDays(1)).stream().findFirst().orElse("");
    }

    @Override public void salvarAnotacao(LocalDate dia, String texto) {
        gravar(EXCLUIR_ANOTACAO, dia);
        if (!texto.isBlank()) gravar(INCLUIR_ANOTACAO, dia, texto);
    }

    private static Integer opcional(ResultSet r, int i) throws SQLException {
        int valor = r.getInt(i);
        return r.wasNull() ? null : valor;
    }

    @Override public List<Categoria> categorias() {
        return ler(CATEGORIAS.sql, r -> new Categoria(r.getLong(1), r.getString(2), r.getString(3),
                r.getBoolean(4), opcional(r, 5), opcional(r, 6), opcional(r, 7), opcional(r, 8)));
    }

    @Override public void salvarCategoria(Categoria c) {
        Regras.validarNome(c, categorias());
        if (c.id == NOVO) gravar(CRIAR_CATEGORIA, c.nome, c.cor, c.arquivada,
                c.inicioJanela, c.fimJanela, c.minimo, c.maximo);
        else gravar(EDITAR_CATEGORIA, c.nome, c.cor, c.arquivada,
                c.inicioJanela, c.fimJanela, c.minimo, c.maximo, c.id);
    }

    public int[] vinculos(long id) {
        return ler(VINCULOS.sql, r -> new int[]{r.getInt(1), r.getInt(2), r.getInt(3)}, id, id, id).get(0);
    }

    @Override public void excluirCategoriaSemVinculos(long id) {
        if (Arrays.stream(vinculos(id)).sum() > 0) throw new IllegalStateException("COM_VINCULOS");
        gravar(EXCLUIR_CATEGORIA, id);
    }

    @Override public void reatribuirVinculos(long origem, long destino) {
        if (origem == destino || categorias().stream().noneMatch(c -> c.id == destino && !c.arquivada))
            throw new IllegalArgumentException("CATEGORIA_INVALIDA");
        for (Periodo p : ler(PLANOS_CATEGORIA.sql, r -> new Periodo(Periodo.Tipo.valueOf(r.getString(1)),
                LocalDate.parse(r.getString(2))), origem)) {
            salvarOrganograma(plano(p).reatribuir(origem, destino));
        }
        gravar(REATRIBUIR_FIXOS, destino, origem);
        gravar(REATRIBUIR_BLOCOS, destino, origem);
    }

    private record Cota(long plano, Long categoria, int minutos) { }

    private List<Cota> cotas(Periodo p) {
        return ler(ORGANOGRAMAS.sql, r -> new Cota(r.getLong(1),
                r.getObject(4) == null ? null : r.getLong(4), r.getInt(5)), p.tipo, p.inicio);
    }

    public Organograma plano(Periodo p) {
        List<Cota> itens = cotas(p);
        if (itens.isEmpty()) return null;
        Map<Long, Integer> dados = new TreeMap<>();
        for (Cota i : itens) if (i.categoria != null) dados.put(i.categoria, i.minutos);
        return new Organograma(p, dados);
    }

    @Override public void salvarOrganograma(Organograma o) {
        List<Cota> itens = cotas(o.periodo);
        long id;
        if (itens.isEmpty()) {
            gravar(CRIAR_ORGANOGRAMA, o.periodo.tipo, o.periodo.inicio);
            id = ultimoId();
        } else {
            id = itens.get(0).plano;
            gravar(LIMPAR_COTAS, id);
        }
        o.cotas.forEach((cat, minutos) -> gravar(INCLUIR_COTA, id, cat, minutos));
    }

    public void excluirPlano(Periodo p) {
        List<Cota> itens = cotas(p);
        if (!itens.isEmpty()) gravar(EXCLUIR_ORGANOGRAMA, itens.get(0).plano);
    }

    private static final LocalDate PRIMEIRO = LocalDate.of(1, 1, 1);
    private static final LocalDate ULTIMO = LocalDate.of(9999, 12, 31);

    public List<Compromisso> series(LocalDate desde, LocalDate fim) {
        Map<Long, Map<LocalDate, Compromisso.Horario>> excecoes = new HashMap<>();
        ler(EXCECOES.sql, r -> {
            excecoes.computeIfAbsent(r.getLong(1), k -> new TreeMap<>()).put(LocalDate.parse(r.getString(2)),
                    "CANCELAR".equals(r.getString(3)) ? null : new Compromisso.Horario(r.getInt(4), r.getInt(5)));
            return true;
        }, desde, fim);
        return ler(FIXOS.sql, r -> new Compromisso(r.getLong(1), r.getLong(2), r.getString(3),
                r.getInt(4), new Compromisso.Horario(r.getInt(5), r.getInt(6)), LocalDate.parse(r.getString(7)),
                r.getString(8) == null ? null : LocalDate.parse(r.getString(8)),
                excecoes.getOrDefault(r.getLong(1), Map.of())), fim, desde);
    }

    public List<Compromisso> series() { return series(PRIMEIRO, ULTIMO); }

    private void limparOcorrencias(long id, LocalDate desde) {
        for (long bloco : ler(BLOCOS_SERIE.sql, r -> {
            if (r.getBoolean(3)) throw new IllegalStateException("SERIE_CONCLUIDA");
            return r.getLong(1);
        }, id, desde)) excluirBloco(bloco);
    }

    public void encerrar(Compromisso c, LocalDate corte) {
        limparOcorrencias(c.id, corte);
        if (!c.desde.isBefore(corte)) {
            gravar(EXCLUIR_FIXO, c.id);
        } else {
            gravar(ENCERRAR_FIXO, corte.minusDays(1), c.id);
            gravar(LIMPAR_EXCECOES, c.id);
            c.excecoes.forEach((dia, h) -> { if (dia.isBefore(corte)) excecao(c.id, dia, h); });
        }
    }

    private void excecao(long id, LocalDate dia, Compromisso.Horario h) {
        gravar(INCLUIR_EXCECAO, id, dia, h == null ? "CANCELAR" : "ALTERAR",
                h == null ? null : h.inicio, h == null ? null : h.duracao);
    }

    @Override public void salvarCompromisso(Compromisso c) {
        Agenda.validarSerie(c, series());
        LocalDate fim = c.ate == null ? ULTIMO : c.ate.plusDays(2);
        ler(INTERVALOS.sql, r -> {
            Agenda.validarFaixa(c, new Intervalo(LocalDate.parse(r.getString(1)), r.getInt(2), r.getInt(3)),
                    r.getString(4));
            return true;
        }, c.desde.minusDays(1), fim);
        long id;
        if (c.id == NOVO) {
            gravar(CRIAR_FIXO, c.categoria, c.titulo, c.mascara, c.padrao.inicio, c.padrao.duracao, c.desde, c.ate);
            id = ultimoId();
        } else {
            id = c.id;
            limparOcorrencias(id, PRIMEIRO);
            gravar(EDITAR_FIXO, c.categoria, c.titulo, c.mascara, c.padrao.inicio, c.padrao.duracao, c.desde, c.ate, id);
            gravar(LIMPAR_EXCECOES, id);
        }
        c.excecoes.forEach((dia, h) -> excecao(id, dia, h));
    }

    private Bloco bloco(ResultSet r, Map<Long, List<Realizado.Parcela>> feitos) throws SQLException {
        long id = r.getLong(1);
        return new Bloco(id, r.getLong(2), new Intervalo(LocalDate.parse(r.getString(3)), r.getInt(4), r.getInt(5)),
                r.getString(6), r.getString(7), Bloco.Origem.valueOf(r.getString(8)),
                r.getObject(9) == null ? null : r.getLong(9), r.getBoolean(10), r.getBoolean(11),
                feitos.containsKey(id) ? new Realizado(feitos.get(id)) : null);
    }

    private List<Bloco> blocos(LocalDate a, LocalDate b) {
        Map<Long, List<Realizado.Parcela>> feitos = new HashMap<>();
        ler(REALIZADO.sql, r -> {
            boolean real = r.getString(5) != null;
            feitos.computeIfAbsent(r.getLong(1), k -> new ArrayList<>()).add(new Realizado.Parcela(
                    LocalDate.parse(r.getString(3)), r.getInt(4), real ? OffsetDateTime.parse(r.getString(5)) : null,
                    real ? OffsetDateTime.parse(r.getString(6)) : null, real ? ZoneId.of(r.getString(7)) : null));
            return true;
        }, a, b, a, b);
        List<Bloco> lista = ler(BLOCOS.sql, r -> bloco(r, feitos), a, b);
        lista.addAll(ler(FORA_PERIODO.sql, r -> bloco(r, feitos), a, b, a, b));
        return lista;
    }

    @Override public Gerador.Entrada carregar(Periodo p, Gerador.Modo modo) {
        Configuracao config = config();
        Set<Periodo> origens = new LinkedHashSet<>();
        origens.add(p);
        for (Periodo.Tipo tipo : Periodo.Tipo.values())
            origens.add(Periodo.contendo(tipo, p.inicio, config.primeiroDia));
        if (p.tipo == Periodo.Tipo.SEMANA)
            origens.add(Periodo.contendo(Periodo.Tipo.MES, p.fim().minusDays(1), config.primeiroDia));
        List<Organograma> planos = new ArrayList<>();
        for (Periodo origem : origens) {
            Organograma o = plano(origem);
            if (o != null) planos.add(o);
        }
        LocalDate a = p.inicio.minusDays(2), b = p.fim().plusDays(1);
        return new Gerador.Entrada(p, config, modo, planos, categorias(), series(a, b),
                blocos(a, b), reservas(p.inicio, p.fim()));
    }

    @Override public void excluirBloco(long id) { gravar(EXCLUIR_BLOCO, id); }

    @Override public void salvarBloco(Bloco b) {
        long id = b.id;
        if (id < 0) {
            gravar(CRIAR_BLOCO, b.categoria, b.horario.dia, b.horario.inicio, b.horario.duracao,
                    b.titulo, b.descricao, b.origem, b.compromisso, b.editado, b.travado);
            id = ultimoId();
        } else {
            gravar(EDITAR_BLOCO, b.categoria, b.horario.dia, b.horario.inicio, b.horario.duracao,
                    b.titulo, b.descricao, b.origem, b.compromisso, b.editado, b.travado, id);
            gravar(LIMPAR_PARCELAS, id);
        }
        if (b.concluido()) for (Realizado.Parcela p : b.realizado.parcelas)
            gravar(INCLUIR_PARCELA, id, p.dia, p.minutos, p.inicio, p.fim, p.fuso);
    }

    public List<Intervalo> reservas(LocalDate a, LocalDate b) {
        return ler(FAIXAS.sql, r -> new Intervalo(LocalDate.parse(r.getString(1)),
                r.getInt(2), r.getInt(3) - r.getInt(2)), a, b);
    }

    @Override public void substituirFaixas(LocalDate dia, List<Intervalo> faixas) {
        gravar(LIMPAR_FAIXAS, dia);
        for (Intervalo h : faixas) if (h.dia.equals(dia)) gravar(INCLUIR_FAIXA, dia, h.inicio, h.inicio + h.duracao);
    }

    private void reservar(Intervalo h, boolean remover) {
        LocalDate dia = h.dia;
        List<Intervalo> faixas = reservas(dia, dia.plusDays(2));
        if (remover) faixas.add(h);
        List<Intervalo> novas = Edicao.faixas(faixas, remover ? null : h);
        substituirFaixas(dia, novas);
        if (h.inicio + h.duracao > 1440) substituirFaixas(dia.plusDays(1), novas);
    }

    public void remover(Bloco b) {
        if (b.concluido() || b.origem == Bloco.Origem.FIXO) throw new IllegalStateException("BLOCO_PROTEGIDO");
        excluirBloco(b.id);
        reservar(b.horario, true);
    }

    public void editar(Bloco b) {
        LocalDate dia = b.horario.dia;
        Regras.validarEdicao(b, blocos(dia.minusDays(1), dia.plusDays(2)),
                series(dia.minusDays(1), dia.plusDays(2)));
        salvarBloco(b);
        reservar(b.horario, false);
    }
}
