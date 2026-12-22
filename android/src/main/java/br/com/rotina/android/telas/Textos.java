package br.com.rotina.android.telas;

import br.com.rotina.core.tempo.*;
import java.time.*;
import java.time.format.*;
import java.util.*;

final class Textos {
    static final Locale BR = Locale.forLanguageTag("pt-BR");
    static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/uuuu", BR)
            .withResolverStyle(ResolverStyle.STRICT);
    private Textos() { }

    static String hora(long m) { return String.format(BR, "%02d:%02d", m / 60, m % 60); }
    static String faixa(Intervalo h) {
        int fim = h.inicio + h.duracao;
        return hora(h.inicio) + " – " + hora(fim % 1440) + (fim >= 1440 ? " +1" : "");
    }
    static String tempo(long m) {
        long n = Math.abs(m);
        return (m < 0 ? "−" : "") + (n < 60 ? n + " min" : n / 60 + "h" +
                (n % 60 == 0 ? "" : String.format(BR, "%02d", n % 60)));
    }
    static String percentual(long decimos) {
        return String.format(BR, "%s%d,%d%%", decimos < 0 ? "−" : "", Math.abs(decimos) / 10, Math.abs(decimos) % 10);
    }
    static String data(LocalDate dia, String formato) {
        String s = dia.format(DateTimeFormatter.ofPattern(formato, BR));
        return s.substring(0, 1).toUpperCase(BR) + s.substring(1);
    }
    static String periodo(Periodo p) {
        switch (p.tipo) {
            case DIA: return data(p.inicio, "EEE, d MMM uuuu");
            case SEMANA: return data(p.inicio, "dd MMM") + " – " + data(p.fim().minusDays(1), "dd MMM uuuu");
            default: return data(p.inicio, "MMMM 'de' uuuu");
        }
    }
    static int minuto(String s) {
        s = s.trim();
        if (!s.matches("[0-9]{1,2}:[0-9]{2}")) throw new IllegalArgumentException("HORA_INVALIDA");
        int h = Integer.parseInt(s.substring(0, s.indexOf(':'))), m = Integer.parseInt(s.substring(s.length()-2));
        if (h > 23 || m > 59) throw new IllegalArgumentException("HORA_INVALIDA");
        return h * 60 + m;
    }
    static int numero(String s) {
        if (!s.trim().matches("[0-9]{1,7}")) throw new IllegalArgumentException("NUMERO_INVALIDO");
        return Integer.parseInt(s.trim());
    }
    static LocalDate lerData(String valor) {
        LocalDate d = LocalDate.parse(valor.trim(), DATA);
        if (d.getYear() < 2 || d.getYear() > 9998) throw new IllegalArgumentException("DATA_INVALIDA");
        return d;
    }
}
