package br.com.rotina.core.tempo;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Objects;

public final class Periodo {
    public enum Tipo { DIA, SEMANA, MES }
    public final Tipo tipo;
    public final LocalDate inicio;
    public final int dias;

    public Periodo(Tipo tipo, LocalDate inicio) {
        this.tipo = Objects.requireNonNull(tipo);
        this.inicio = Objects.requireNonNull(inicio);
        if (tipo == Tipo.MES && inicio.getDayOfMonth() != 1) throw new IllegalArgumentException("INICIO_MES");
        dias = tipo == Tipo.DIA ? 1 : tipo == Tipo.SEMANA ? 7 : inicio.lengthOfMonth();
    }

    public static Periodo contendo(Tipo tipo, LocalDate data, DayOfWeek primeiroDia) {
        if (tipo == Tipo.MES) data = data.withDayOfMonth(1);
        if (tipo == Tipo.SEMANA) data = data.minusDays(
                (data.getDayOfWeek().getValue() - primeiroDia.getValue() + 7) % 7);
        return new Periodo(tipo, data);
    }

    public int minutos() { return dias * 1440; }
    public LocalDate fim() { return inicio.plusDays(dias); }
    public long base() { return inicio.toEpochDay() * 1440L; }
    public boolean contem(LocalDate dia) { return !dia.isBefore(inicio) && dia.isBefore(fim()); }

    @Override public int hashCode() { return Objects.hash(tipo, inicio); }
    @Override public boolean equals(Object obj) {
        if (!(obj instanceof Periodo)) return false;
        Periodo outro = (Periodo) obj;
        return tipo == outro.tipo && inicio.equals(outro.inicio);
    }
}
