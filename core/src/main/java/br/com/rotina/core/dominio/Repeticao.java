package br.com.rotina.core.dominio;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;

/** A referência é preservada ao dividir uma série ativa para editar o futuro. */
public final class Repeticao {
    public enum Unidade { DIA, SEMANA, MES, ANO }
    public final Unidade unidade;
    public final int intervalo;
    public final LocalDate referencia;

    public Repeticao(Unidade unidade, int intervalo, LocalDate referencia) {
        if (intervalo < 1 || intervalo > 9999) throw new IllegalArgumentException("REPETICAO_INVALIDA");
        this.unidade = Objects.requireNonNull(unidade);
        this.intervalo = intervalo;
        this.referencia = Objects.requireNonNull(referencia);
    }

    public static Repeticao configurar(Unidade unidade, String quantidade, LocalDate inicio,
                                       DayOfWeek primeiroDia, Repeticao manter) {
        if (!quantidade.trim().matches("[0-9]{1,4}")) throw new IllegalArgumentException("REPETICAO_INVALIDA");
        int n = Integer.parseInt(quantidade.trim());
        if (manter != null && manter.unidade == unidade && manter.intervalo == n) return manter;
        LocalDate base = unidade == Unidade.SEMANA && n > 1
                ? inicio.with(TemporalAdjusters.previousOrSame(primeiroDia)) : inicio;
        return new Repeticao(unidade, n, base);
    }

    public int cicloEmDias() {
        if (unidade == Unidade.DIA) return intervalo;
        if (unidade == Unidade.SEMANA) return 7 * intervalo;
        return 0;
    }

    /** Primeira data elegível a partir de 'dia', sem percorrer os dias entre ocorrências. */
    LocalDate proxima(LocalDate dia, int mascara) {
        if (unidade == Unidade.MES || unidade == Unidade.ANO) {
            int passo = unidade == Unidade.MES ? intervalo : intervalo * 12;
            long meses = (dia.getYear() - referencia.getYear()) * 12L
                    + dia.getMonthValue() - referencia.getMonthValue();
            long salto = meses / passo * passo;
            // Sempre somar à data original. Fevereiro não muda o dia de março.
            LocalDate candidata = referencia.plusMonths(salto);
            return candidata.isBefore(dia) ? referencia.plusMonths(salto + passo) : candidata;
        }
        int ciclo = cicloEmDias();
        int posicao = (int) ((dia.toEpochDay() - referencia.toEpochDay()) % ciclo);
        if (unidade == Unidade.DIA) return posicao == 0 ? dia : dia.plusDays(ciclo - posicao);
        if (posicao >= 7) {
            dia = dia.plusDays(ciclo - posicao);
            posicao = 0;
        }
        int deslocamento = 0;
        while ((mascara & (1 << ((dia.getDayOfWeek().getValue() - 1 + deslocamento) % 7))) == 0)
            deslocamento++;
        if (posicao + deslocamento >= 7) deslocamento += ciclo - 7;
        return dia.plusDays(deslocamento);
    }
}
