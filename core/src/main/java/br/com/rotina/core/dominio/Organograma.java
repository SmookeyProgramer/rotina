package br.com.rotina.core.dominio;

import br.com.rotina.core.tempo.Periodo;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

public final class Organograma {
    public final Periodo periodo;
    public final Map<Long, Integer> cotas;
    public final int livre;

    public Organograma(Periodo periodo, Map<Long, Integer> cotas) {
        this.periodo = periodo;
        this.cotas = Collections.unmodifiableMap(new TreeMap<>(cotas));
        long total = soma(this.cotas);
        if (total > periodo.minutos()) throw new Excesso(total - periodo.minutos());
        livre = periodo.minutos() - (int) total;
    }

    private static long soma(Map<Long, Integer> cotas) {
        long soma = 0;
        for (Map.Entry<Long, Integer> item : cotas.entrySet()) {
            if (item.getKey() <= 0 || item.getValue() < 0) throw new IllegalArgumentException("COTA_INVALIDA");
            soma += item.getValue();
        }
        return soma;
    }

    public Organograma reatribuir(long de, long para) {
        Map<Long, Integer> novas = new TreeMap<>(cotas);
        Integer valor = novas.remove(de);
        if (valor != null) novas.merge(para, valor, Integer::sum);
        return new Organograma(periodo, novas);
    }

    public static final class Excesso extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        public final long minutos;
        private Excesso(long minutos) {
            super("COTA_EXCEDIDA");
            this.minutos = minutos;
        }
    }
}
