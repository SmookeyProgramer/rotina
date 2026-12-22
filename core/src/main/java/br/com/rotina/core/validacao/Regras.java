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
            LocalDate inicio = b.desde.minusDays(delta);
            if (inicio.isBefore(a.desde)) inicio = a.desde;
            Set<LocalDate> candidatos = new TreeSet<>(a.excecoes.keySet());
            for (LocalDate dia : b.excecoes.keySet()) candidatos.add(dia.minusDays(delta));
            for (int d = 0; d < 7; d++) {
                LocalDate dia = inicio.plusDays(d);
                while (a.excecoes.containsKey(dia) || b.excecoes.containsKey(dia.plusDays(delta)))
                    dia = dia.plusWeeks(1);
                candidatos.add(dia);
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
}
