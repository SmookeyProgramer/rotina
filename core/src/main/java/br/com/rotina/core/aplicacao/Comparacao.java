package br.com.rotina.core.aplicacao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Periodo;
import java.util.*;

public final class Comparacao {
    public final long planejado, realizado, cota;

    private Comparacao(long plano, long feito, long cota) {
        planejado = plano;
        realizado = feito;
        this.cota = cota;
    }

    public long diferenca() { return realizado - planejado; }
    public long saldo() { return cota - realizado; }
    public Long percentualEmDecimos() {
        if (planejado == 0) return null;
        long valor = (Math.abs(diferenca()) * 1000 + planejado / 2) / planejado;
        return diferenca() < 0 ? -valor : valor;
    }

    /** Incluir também blocos com realizado dentro do período e planejamento fora dele. */
    public static Map<Long, Comparacao> porCategoria(Periodo periodo, Collection<Bloco> blocos,
                                                      Organograma plano) {
        Map<Long, long[]> dados = new TreeMap<>();
        if (plano != null) {
            if (!periodo.equals(plano.periodo)) throw new IllegalArgumentException("PERIODO_DIVERGENTE");
            plano.cotas.forEach((id, cota) -> dados.put(id, new long[]{0, 0, cota}));
        }
        for (Bloco b : blocos) {
            int previsto = b.horario.minutos(periodo);
            long feito = 0;
            boolean temParcela = false;
            if (b.concluido()) for (Realizado.Parcela p : b.realizado.parcelas) {
                if (periodo.contem(p.dia)) {
                    feito += p.minutos;
                    temParcela = true;
                }
            }
            if (previsto == 0 && !temParcela) continue;
            long[] item = dados.computeIfAbsent(b.categoria, k -> new long[3]);
            item[0] += previsto;
            item[1] += feito;
        }
        Map<Long, Comparacao> resultado = new TreeMap<>();
        dados.forEach((id, v) -> resultado.put(id, new Comparacao(v[0], v[1], v[2])));
        return Collections.unmodifiableMap(resultado);
    }

    public static Comparacao total(Collection<Comparacao> itens) {
        long plano = 0, feito = 0, cota = 0;
        for (Comparacao c : itens) {
            plano += c.planejado;
            feito += c.realizado;
            cota += c.cota;
        }
        return new Comparacao(plano, feito, cota);
    }
}
