package br.com.rotina.core.dominio;

import br.com.rotina.core.tempo.Intervalo;
import java.time.*;
import java.util.*;

/** Parcelas de uma conclusão, inclusive quando o usuário confirmou zero minutos. */
public final class Realizado {
    public static final class Parcela {
        public final LocalDate dia;
        public final int minutos;
        public final OffsetDateTime inicio, fim;
        public final ZoneId fuso;

        public Parcela(LocalDate dia, int minutos, OffsetDateTime inicio, OffsetDateTime fim, ZoneId fuso) {
            if (minutos < 0 || (inicio == null) != (fim == null) || (inicio == null) != (fuso == null))
                throw new IllegalArgumentException("PARCELA_INVALIDA");
            if (inicio != null && (inicio.getSecond() != 0 || fim.getSecond() != 0 ||
                    inicio.getNano() != 0 || fim.getNano() != 0 ||
                    !inicio.toLocalDate().equals(dia) || !Duration.between(inicio, fim).equals(Duration.ofMinutes(minutos))))
                throw new IllegalArgumentException("DURACAO_DIVERGENTE");
            this.dia = Objects.requireNonNull(dia);
            this.minutos = minutos;
            this.inicio = inicio;
            this.fim = fim;
            this.fuso = fuso;
        }
    }

    public final List<Parcela> parcelas;
    public Realizado(Collection<Parcela> dados) {
        TreeMap<LocalDate, Parcela> mapa = new TreeMap<>();
        for (Parcela p : dados) {
            if (mapa.put(p.dia, p) != null) throw new IllegalArgumentException("DIA_DUPLICADO");
        }
        if (mapa.isEmpty()) throw new IllegalArgumentException("SEM_PARCELAS");
        parcelas = Collections.unmodifiableList(new ArrayList<>(mapa.values()));
    }

    public static Realizado informar(Intervalo plano, int minutos) {
        if (minutos < 0) throw new IllegalArgumentException("MINUTOS_NEGATIVOS");
        int trecho = Math.min(1440 - plano.inicio, plano.duracao);
        // Maiores restos para dois dias, favorecendo a data inicial em empate.
        int primeiro = (int) (((long) minutos * trecho + plano.duracao / 2) / plano.duracao);
        List<Parcela> dados = new ArrayList<>();
        dados.add(new Parcela(plano.dia, primeiro, null, null, null));
        if (trecho < plano.duracao)
            dados.add(new Parcela(plano.dia.plusDays(1), minutos - primeiro, null, null, null));
        return new Realizado(dados);
    }

    public static ZonedDateTime resolver(LocalDateTime hora, ZoneId zona, ZoneOffset escolha) {
        List<ZoneOffset> opcoes = zona.getRules().getValidOffsets(hora);
        if (opcoes.isEmpty()) throw new IllegalArgumentException("HORA_INEXISTENTE");
        if (opcoes.size() > 1 && escolha == null) throw new IllegalArgumentException("HORA_AMBIGUA");
        if (escolha != null && !opcoes.contains(escolha)) throw new IllegalArgumentException("OFFSET_INVALIDO");
        return ZonedDateTime.ofStrict(hora, escolha == null ? opcoes.get(0) : escolha, zona);
    }

    public static Realizado entre(ZonedDateTime inicio, ZonedDateTime fim, Integer informado) {
        if (fim.isBefore(inicio)) throw new IllegalArgumentException("FIM_ANTERIOR");
        long total = Duration.between(inicio, fim).toMinutes();
        if (informado != null && total != informado) throw new IllegalArgumentException("DURACAO_DIVERGENTE");
        ZoneId zona = inicio.getZone();
        ZonedDateTime limite = fim.withZoneSameInstant(zona);
        List<Parcela> dados = new ArrayList<>();
        ZonedDateTime atual = inicio;
        do {
            ZonedDateTime corte = atual.toLocalDate().plusDays(1).atStartOfDay(zona);
            if (corte.isAfter(limite)) corte = limite;
            dados.add(new Parcela(atual.toLocalDate(), (int) Duration.between(atual, corte).toMinutes(),
                    atual.toOffsetDateTime(), corte.toOffsetDateTime(), zona));
            atual = corte;
        } while (atual.isBefore(limite));
        return new Realizado(dados);
    }
}
