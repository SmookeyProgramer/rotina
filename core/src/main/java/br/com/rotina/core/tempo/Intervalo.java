package br.com.rotina.core.tempo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/** Intervalo civil semiaberto, independente do fuso. */
public final class Intervalo {
    public final LocalDate dia;
    public final int inicio, duracao;

    public Intervalo(LocalDate dia, int inicio, int duracao) {
        this.dia = Objects.requireNonNull(dia);
        if (inicio < 0 || inicio >= 1440 || duracao < 1 || duracao > 1440)
            throw new IllegalArgumentException("INTERVALO_INVALIDO");
        this.inicio = inicio;
        this.duracao = duracao;
    }

    public static Intervalo entre(LocalDate dia, int inicio, int fim, boolean diaInteiro) {
        if (fim < 0 || fim >= 1440 || (inicio == fim) != diaInteiro)
            throw new IllegalArgumentException("FIM_INVALIDO");
        return new Intervalo(dia, inicio, fim > inicio ? fim - inicio : fim + 1440 - inicio);
    }

    public long de() { return dia.toEpochDay() * 1440L + inicio; }
    public long ate() { return de() + duracao; }
    public LocalDateTime fim() { return dia.atStartOfDay().plusMinutes(inicio + duracao); }
    public boolean sobrepoe(Intervalo outro) { return de() < outro.ate() && outro.de() < ate(); }
    public int minutos(Periodo periodo) {
        long base = periodo.base();
        return (int) Math.max(0, Math.min(ate(), base + periodo.minutos()) - Math.max(de(), base));
    }

    @Override public int hashCode() { return Objects.hash(dia, inicio, duracao); }
    @Override public boolean equals(Object obj) {
        if (!(obj instanceof Intervalo)) return false;
        Intervalo outro = (Intervalo) obj;
        return outro.de() == de() && outro.duracao == duracao;
    }
}
