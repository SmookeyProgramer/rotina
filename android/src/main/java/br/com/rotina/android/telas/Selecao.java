package br.com.rotina.android.telas;

import java.util.*;

/** Faixas inclusivas, com índices a partir de zero como no PrintManager. */
final class Selecao {
    private final int quantidade;
    private final BitSet escolhidas;

    Selecao(int quantidade) {
        this.quantidade = quantidade;
        escolhidas = new BitSet(quantidade);
    }

    void incluir(int de, int ate) {
        if (de < 0 || ate < de) throw new IllegalArgumentException("FAIXA_INVALIDA");
        if (de < quantidade) escolhidas.set(de, Math.min(ate,quantidade-1)+1);
    }

    List<int[]> faixas() {
        List<int[]> resultado = new ArrayList<>();
        for (int i=escolhidas.nextSetBit(0); i>=0; i=escolhidas.nextSetBit(i)) {
            int fim = escolhidas.nextClearBit(i);
            resultado.add(new int[]{i,fim-1});
            i = fim;
        }
        return resultado;
    }
}
