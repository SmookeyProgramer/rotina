package br.com.rotina.core.dominio;

import java.time.DayOfWeek;
import java.util.Objects;

public final class Configuracao {
    public static final Configuracao PADRAO = new Configuracao(15, DayOfWeek.MONDAY);
    public final int passo;
    public final DayOfWeek primeiroDia;

    public Configuracao(int passo, DayOfWeek primeiroDia) {
        if (passo != 5 && passo != 10 && passo != 15 && passo != 30)
            throw new IllegalArgumentException("PASSO_INVALIDO");
        this.passo = passo;
        this.primeiroDia = Objects.requireNonNull(primeiroDia);
    }
}
