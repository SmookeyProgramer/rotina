package br.com.rotina.core.aplicacao;

import br.com.rotina.core.dominio.Bloco;
import br.com.rotina.core.tempo.Intervalo;
import java.time.LocalDate;
import java.util.*;

public final class Edicao {
    private Edicao() { }

    public static Bloco duplicar(Bloco b, long id, Intervalo horario) {
        if (b.id == id) throw new IllegalArgumentException("ID_REPETIDO");
        return new Bloco(id, b.categoria, horario, b.titulo, b.descricao,
                Bloco.Origem.MANUAL, null, true, false, null);
    }

    public static List<Bloco> dividir(Bloco b, int primeiraParte, long novoId) {
        if (b.concluido() || b.origem == Bloco.Origem.FIXO) throw new IllegalArgumentException("BLOCO_PROTEGIDO");
        Intervalo h = b.horario;
        if (primeiraParte <= 0 || primeiraParte >= h.duracao) throw new IllegalArgumentException("CORTE_INVALIDO");
        int corte = h.inicio + primeiraParte;
        Intervalo primeira = new Intervalo(h.dia, h.inicio, primeiraParte);
        Intervalo segunda = new Intervalo(h.dia.plusDays(corte / 1440), corte % 1440, h.duracao - primeiraParte);
        return Arrays.asList(b.editar(primeira, b.titulo, b.descricao), duplicar(b, novoId, segunda).travar(b.travado));
    }

    public static List<Intervalo> reservarRemocao(Bloco b, Collection<Intervalo> reservas) {
        if (b.concluido() || b.origem == Bloco.Origem.FIXO) throw new IllegalArgumentException("BLOCO_PROTEGIDO");
        List<Intervalo> todas = new ArrayList<>(reservas);
        todas.add(b.horario);
        return faixas(todas, null);
    }

    /** Corta à meia-noite, une reservas adjacentes e libera apenas a faixa escolhida. */
    public static List<Intervalo> faixas(Collection<Intervalo> reservas, Intervalo liberar) {
        List<Intervalo> ordem = new ArrayList<>(reservas);
        ordem.sort(Comparator.comparingLong(Intervalo::de));
        List<Intervalo> saida = new ArrayList<>();
        long inicio = 0, fim = Long.MIN_VALUE;
        for (Intervalo faixa : ordem) {
            if (faixa.de() > fim) {
                if (fim > inicio) recortar(saida, inicio, fim, liberar);
                inicio = faixa.de();
            }
            fim = Math.max(fim, faixa.ate());
        }
        if (fim > inicio) recortar(saida, inicio, fim, liberar);
        return Collections.unmodifiableList(saida);
    }

    private static void recortar(List<Intervalo> lista, long inicio, long fim, Intervalo liberar) {
        if (liberar != null && inicio < liberar.ate() && fim > liberar.de()) {
            recortar(lista, inicio, Math.min(fim, liberar.de()), null);
            recortar(lista, Math.max(inicio, liberar.ate()), fim, null);
            return;
        }
        while (inicio < fim) {
            int minuto = (int) Math.floorMod(inicio, 1440L);
            int duracao = (int) Math.min(fim - inicio, 1440 - minuto);
            lista.add(new Intervalo(LocalDate.ofEpochDay(Math.floorDiv(inicio, 1440L)), minuto, duracao));
            inicio += duracao;
        }
    }
}
