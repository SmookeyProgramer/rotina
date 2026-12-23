package br.com.rotina.core.validacao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Intervalo;
import java.time.LocalDate;
import java.util.*;

public final class Regras {
    private Regras() { }

    public static void validarExclusao(long id, Collection<Bloco> blocos, Collection<Organograma> planos,
                                       Collection<Compromisso> fixos) {
        for (Bloco b : blocos) if (b.categoria == id) throw new IllegalStateException("CATEGORIA_COM_BLOCOS");
        for (Organograma o : planos) if (o.cotas.containsKey(id)) throw new IllegalStateException("CATEGORIA_COM_COTAS");
        for (Compromisso c : fixos) if (c.categoria == id) throw new IllegalStateException("CATEGORIA_COM_FIXOS");
    }

    public static void validarNome(Categoria nova, Collection<Categoria> existentes) {
        for (Categoria c : existentes)
            if (c.id != nova.id && c.nome.equalsIgnoreCase(nova.nome))
                throw new IllegalArgumentException("NOME_DUPLICADO");
    }

    public static void validarEdicao(Bloco novo, Collection<Bloco> outros, Collection<Compromisso> fixos) {
        if (novo.origem == Bloco.Origem.FIXO) throw new IllegalArgumentException("EDITAR_SERIE");
        for (Bloco b : outros)
            if (novo.id != b.id && b.horario.sobrepoe(novo.horario))
                throw new IllegalArgumentException("SOBREPOSICAO");
        for (Compromisso fixo : fixos) {
            for (int d = -1; d <= 1; d++) {
                Intervalo i = fixo.ocorrencia(novo.horario.dia.plusDays(d));
                if (i != null && i.sobrepoe(novo.horario)) throw new IllegalArgumentException("CONFLITO_FIXO");
            }
        }
    }

    /** Procura a primeira colisão sem expandir uma série ilimitada. */
    public static LocalDate primeiroConflito(Compromisso a, Compromisso b) {
        LocalDate primeiro = null;
        for (int delta = -1; delta <= 1; delta++) {
            if (a.id == b.id && delta <= 0) continue;
            Set<LocalDate> candidatos = new TreeSet<>(a.excecoes.keySet());
            for (LocalDate dia : b.excecoes.keySet()) candidatos.add(dia.minusDays(delta));
            int inicioB = b.padrao.inicio + delta * 1440;
            if (a.padrao.inicio < inicioB + b.padrao.duracao && inicioB < a.padrao.inicio + a.padrao.duracao) {
                LocalDate encontro = primeiroEncontro(a, b, delta, candidatos);
                if (encontro != null) candidatos.add(encontro);
            }
            for (LocalDate dia : candidatos) {
                Intervalo x = a.ocorrencia(dia);
                Intervalo y = b.ocorrencia(dia.plusDays(delta));
                if (x != null && y != null && x.sobrepoe(y)) {
                    LocalDate data = x.dia.isAfter(y.dia) ? x.dia : y.dia;
                    if (primeiro == null || data.isBefore(primeiro)) primeiro = data;
                    break;
                }
            }
        }
        return primeiro;
    }

    /** Avança diretamente até a próxima ocorrência possível da série mais atrasada.
     * Exceções são analisadas à parte porque podem alterar os horários. */
    private static LocalDate primeiroEncontro(Compromisso a, Compromisso b, int delta, Set<LocalDate> excecoes) {
        LocalDate inicio = b.desde.minusDays(delta);
        if (inicio.isBefore(a.desde)) inicio = a.desde;
        int x = a.repeticao.cicloEmDias(), y = b.repeticao.cicloEmDias();
        long ciclo = (long) x * y;
        LocalDate limite = ciclo == 0 ? null : inicio.plusDays(ciclo);
        LocalDate dia = a.proximaPrevista(inicio);
        while (dia != null && (limite == null || dia.isBefore(limite))) {
            LocalDate outro = b.proximaPrevista(dia.plusDays(delta));
            if (outro == null) return null;
            LocalDate candidato = outro.minusDays(delta);
            if (candidato.equals(dia)) {
                if (!excecoes.contains(dia)) return dia;
                candidato = dia.plusDays(1);
                if (limite != null) limite = candidato.plusDays(ciclo);
            }
            dia = a.proximaPrevista(candidato);
        }
        return null;
    }
}
