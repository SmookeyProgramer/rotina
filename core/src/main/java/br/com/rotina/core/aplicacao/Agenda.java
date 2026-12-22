package br.com.rotina.core.aplicacao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.impressao.Rascunho;
import br.com.rotina.core.tempo.*;
import br.com.rotina.core.validacao.Regras;
import java.time.LocalDate;
import java.util.*;

/** Projeta séries ainda não gravadas, sem alterar o banco ao navegar no calendário. */
public final class Agenda {
    private Agenda() { }

    public static void validarPasso(Intervalo h, int passo) {
        if (passo <= 0 || h.inicio % passo != 0 || h.duracao % passo != 0)
            throw new IllegalArgumentException("PASSO_INVALIDO");
    }

    /** A ordem no papel e o nome impresso da categoria não alteram os cadastros. */
    public static final class Alteracoes {
        public final List<Bloco> editar, remover;

        public Alteracoes(Rascunho rascunho, List<Bloco> agenda, int passo) {
            Map<Long, Rascunho.Item> itens = new HashMap<>();
            for (Rascunho.Item item : rascunho.itens()) itens.put(item.bloco, item);
            List<Bloco> ajustes = new ArrayList<>(), exclusoes = new ArrayList<>();
            Periodo dia = new Periodo(Periodo.Tipo.DIA, rascunho.dia);
            for (Bloco b : agenda) {
                if (b.horario.minutos(dia) == 0) continue;
                Rascunho.Item item = itens.get(b.id);
                if (item == null) {
                    if (b.concluido() || b.origem == Bloco.Origem.FIXO)
                        throw new IllegalStateException("BLOCO_PROTEGIDO");
                    exclusoes.add(b);
                    continue;
                }
                Intervalo h = aplicarHorario(b.horario, rascunho.dia, item.inicio, item.fim);
                if (!h.equals(b.horario)) validarPasso(h, passo);
                if (!h.equals(b.horario) || !item.tarefa.equals(b.titulo))
                    ajustes.add(b.editar(h, item.tarefa, b.descricao));
            }
            if (exclusoes.isEmpty() && ajustes.isEmpty()) throw new IllegalStateException("SEM_ALTERACOES");
            editar = Collections.unmodifiableList(ajustes);
            remover = Collections.unmodifiableList(exclusoes);
        }
    }

    public static List<Bloco> projetar(Gerador.Entrada dados) {
        List<Bloco> resultado = new ArrayList<>();
        Map<Long, Set<LocalDate>> existentes = new HashMap<>();
        for (Bloco b : dados.blocos) {
            if (b.horario.minutos(dados.periodo) > 0) resultado.add(b);
            if (b.compromisso != null)
                existentes.computeIfAbsent(b.compromisso, k -> new HashSet<>()).add(b.horario.dia);
        }
        long temporario = -1;
        for (Compromisso c : dados.fixos) {
            Set<LocalDate> gravadas = existentes.getOrDefault(c.id, Collections.emptySet());
            for (LocalDate dia = dados.periodo.inicio.minusDays(1); dia.isBefore(dados.periodo.fim()); dia = dia.plusDays(1)) {
                Intervalo h = c.ocorrencia(dia);
                if (h == null || gravadas.contains(dia) || h.minutos(dados.periodo) == 0) continue;
                resultado.add(new Bloco(temporario--, c.categoria, h, c.titulo, "", Bloco.Origem.FIXO,
                        c.id, false, false, null));
            }
        }
        resultado.sort(Bloco.ORDEM);
        return Collections.unmodifiableList(resultado);
    }

    public static void validarSerie(Compromisso nova, List<Compromisso> series) {
        List<Compromisso> comparar = new ArrayList<>(series);
        comparar.removeIf(s -> s.id == nova.id);
        comparar.add(nova);
        for (Compromisso outra : comparar) {
            LocalDate conflito = Regras.primeiroConflito(nova, outra);
            if (conflito != null) throw new Conflito(conflito, outra.titulo);
        }
    }

    public static void validarFaixa(Compromisso serie, Intervalo h, String titulo) {
        for (int i = -1; i <= 1; i++) {
            Intervalo fixo = serie.ocorrencia(h.dia.plusDays(i));
            if (fixo != null && fixo.sobrepoe(h)) throw new Conflito(h.dia, titulo);
        }
    }

    public static final class Conflito extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        public final LocalDate dia;
        public final String titulo;

        public Conflito(LocalDate dia, String titulo) {
            super("CONFLITO_FIXO");
            this.dia = dia;
            this.titulo = titulo;
        }
    }

    /** Conserva o trecho externo do dia ao aplicar uma edição do checklist. */
    public static Intervalo aplicarHorario(Intervalo original, LocalDate dia, int inicio, int fim) {
        long base = dia.toEpochDay() * 1440L;
        long de = base + inicio;
        long ate = base + fim;
        if (original.de() < base) {
            if (inicio != 0) throw new IllegalArgumentException("EDITAR_NOITE");
            de = original.de();
        }
        if (original.ate() > base + 1440) {
            if (fim != 1440) throw new IllegalArgumentException("EDITAR_NOITE");
            ate = original.ate();
        }
        return new Intervalo(original.dia, (int) Math.floorMod(de, 1440L), (int) (ate - de));
    }
}
