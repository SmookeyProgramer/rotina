package br.com.rotina.core.persistencia;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.portas.Repositorio;
import br.com.rotina.core.tempo.*;
import br.com.rotina.core.validacao.Regras;
import java.time.*;
import java.util.*;
import static br.com.rotina.core.persistencia.Sql.Consulta.*;
import static br.com.rotina.core.persistencia.Sql.Gravacao.*;

/** Mapeamento das consultas do núcleo. Cada plataforma controla a conexão e as transações. */
public abstract class BaseSqlite implements Repositorio, Repositorio.Sessao, java.io.Closeable {
    public static final long NOVO = Long.MAX_VALUE;

    /** Colunas numeradas a partir de um, na ordem dos SELECTs compartilhados. */
    protected interface Registro {
        String getString(int coluna);
        int getInt(int coluna);
        long getLong(int coluna);
        default boolean getBoolean(int coluna) { return getInt(coluna) != 0; }
    }

    @FunctionalInterface protected interface Linha<T> {
        T mapear(Registro r);
    }

    protected abstract <T> List<T> ler(String sql, Linha<T> funcao, Object... argumentos);
    protected abstract void executar(String sql, Object... argumentos);
    protected abstract long ultimoId();
    protected abstract BaseSqlite abrirCopia(java.nio.file.Path caminho, boolean leitura) throws java.io.IOException;

    private void gravar(Sql.Gravacao comando, Object... args) { executar(comando.sql(), args); }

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
        if (!texto.trim().isEmpty()) gravar(INCLUIR_ANOTACAO, dia, texto);
    }

    private static Integer opcional(Registro r, int i) {
        return r.getString(i) == null ? null : r.getInt(i);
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
        return ler(VINCULOS.sql, r -> new int[]{r.getInt(1), r.getInt(2), r.getInt(3), r.getInt(4)}, id, id, id, id).get(0);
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
        executar("UPDATE tarefas SET categoria_id=? WHERE categoria_id=?", destino, origem);
    }

    private static final class Cota {
        final long plano;
        final Long categoria;
        final int minutos;
        Cota(long plano, Long categoria, int minutos) {
            this.plano = plano;
            this.categoria = categoria;
            this.minutos = minutos;
        }
    }

    private List<Cota> cotas(Periodo p) {
        return ler(ORGANOGRAMAS.sql, r -> new Cota(r.getLong(1),
                r.getString(4) == null ? null : r.getLong(4), r.getInt(5)), p.tipo, p.inicio);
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

    private static final String TAREFAS = "SELECT id,tipo,inicio,categoria_id,dia,titulo,nota,icone,minutos,concluida FROM tarefas ";

    private static Tarefa tarefa(Registro r) {
        return new Tarefa(r.getLong(1), new Periodo(Periodo.Tipo.valueOf(r.getString(2)), LocalDate.parse(r.getString(3))),
                r.getString(4) == null ? 0 : r.getLong(4), r.getString(5) == null ? null : LocalDate.parse(r.getString(5)),
                r.getString(6), r.getString(7), Tarefa.Icone.valueOf(r.getString(8)), opcional(r, 9), r.getBoolean(10));
    }

    public List<Tarefa> tarefas(Periodo p) {
        return ler(TAREFAS + "WHERE tipo=? AND inicio=? ORDER BY id", BaseSqlite::tarefa, p.tipo, p.inicio);
    }

    public List<Tarefa> tarefasParaImprimir(Periodo p) {
        // A consulta única não duplica uma tarefa semanal que também tenha data.
        return ler(TAREFAS + "WHERE (tipo=? AND inicio=?) OR (dia>=? AND dia<?) ORDER BY dia,id",
                BaseSqlite::tarefa, p.tipo, p.inicio, p.inicio, p.fim());
    }

    public Map<LocalDate,String> notas(Periodo p) {
        Map<LocalDate,String> resultado = new TreeMap<>();
        ler(ANOTACOES.sql, r -> resultado.put(LocalDate.parse(r.getString(1)), r.getString(2)), p.inicio, p.fim());
        return resultado;
    }

    public void salvarTarefa(Tarefa t) {
        Long categoria = t.categoria == 0 ? null : t.categoria;
        if (t.id == 0) {
            executar("INSERT INTO tarefas(tipo,inicio,categoria_id,dia,titulo,nota,icone,minutos,concluida) " +
                    "VALUES (?,?,?,?,?,?,?,?,?)", t.periodo.tipo, t.periodo.inicio, categoria, t.dia,
                    t.titulo, t.nota, t.icone, t.minutos, t.concluida);
        } else {
            executar("UPDATE tarefas SET categoria_id=?,dia=?,titulo=?,nota=?,icone=?,minutos=?,concluida=? " +
                    "WHERE id=? AND tipo=? AND inicio=?", categoria, t.dia, t.titulo, t.nota, t.icone, t.minutos,
                    t.concluida, t.id, t.periodo.tipo, t.periodo.inicio);
        }
    }

    public void excluirTarefa(Tarefa t) {
        executar("DELETE FROM tarefas WHERE id=? AND tipo=? AND inicio=?", t.id, t.periodo.tipo, t.periodo.inicio);
    }

    public void apagarChecklistDiaria(LocalDate dia) {
        executar("DELETE FROM tarefas WHERE tipo='DIA' AND inicio=?", dia);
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
                excecoes.getOrDefault(r.getLong(1), Collections.emptyMap()),
                new Repeticao(Repeticao.Unidade.valueOf(r.getString(9)), r.getInt(10),
                        LocalDate.parse(r.getString(11)))), fim, desde);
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
            executar("DELETE FROM repeticoes_fixas WHERE compromisso_id=?", id);
        }
        Repeticao regra = c.repeticao;
        if (regra.unidade != Repeticao.Unidade.SEMANA || regra.intervalo != 1)
            executar("INSERT INTO repeticoes_fixas(compromisso_id,unidade,intervalo,referencia) VALUES (?,?,?,?)",
                    id, regra.unidade, regra.intervalo, regra.referencia);
        c.excecoes.forEach((dia, h) -> excecao(id, dia, h));
    }

    private Bloco bloco(Registro r, Map<Long, List<Realizado.Parcela>> feitos) {
        long id = r.getLong(1);
        return new Bloco(id, r.getLong(2), new Intervalo(LocalDate.parse(r.getString(3)), r.getInt(4), r.getInt(5)),
                r.getString(6), r.getString(7), Bloco.Origem.valueOf(r.getString(8)),
                r.getString(9) == null ? null : r.getLong(9), r.getBoolean(10), r.getBoolean(11),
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
