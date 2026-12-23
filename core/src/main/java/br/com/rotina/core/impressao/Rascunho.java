package br.com.rotina.core.impressao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Periodo;
import java.time.LocalDate;
import java.util.*;

/** Edições de impressão isoladas dos blocos da agenda. */
public final class Rascunho {
    public static final class Item {
        public final long bloco;
        public final String categoria, tarefa;
        public final int inicio, fim;
        public final boolean fixo, concluido;
        public Item(long bloco, String categoria, String tarefa, int inicio, int fim) {
            this(bloco, categoria, tarefa, inicio, fim, false, false);
        }
        private Item(long bloco, String categoria, String tarefa, int inicio, int fim, boolean fixo, boolean concluido) {
            this.fixo = fixo;
            this.concluido = concluido;
            if (inicio < 0 || inicio >= fim || fim > 1440) throw new IllegalArgumentException("FAIXA_INVALIDA");
            this.bloco = bloco;
            this.categoria = Objects.requireNonNull(categoria);
            this.tarefa = Objects.requireNonNull(tarefa);
            this.inicio = inicio;
            this.fim = fim;
        }
    }

    public final LocalDate dia;
    private final List<Item> itens = new ArrayList<>();

    public Rascunho(LocalDate dia, Collection<Bloco> blocos, Map<Long, Categoria> categorias) {
        this.dia = dia;
        Periodo periodo = new Periodo(Periodo.Tipo.DIA, dia);
        List<Bloco> ordenados = new ArrayList<>(blocos);
        ordenados.sort(Bloco.ORDEM);
        for (Bloco b : ordenados) {
            int tempo = b.horario.minutos(periodo);
            if (tempo == 0) continue;
            int inicio = Math.max(0, (int) (b.horario.de() - periodo.base()));
            Categoria categoria = categorias.get(b.categoria);
            if (categoria == null) throw new IllegalArgumentException("CATEGORIA_AUSENTE");
            itens.add(new Item(b.id, categoria.nome, b.titulo, inicio, inicio + tempo,
                    b.origem == Bloco.Origem.FIXO, b.concluido()));
        }
    }

    public List<Item> itens() { return Collections.unmodifiableList(new ArrayList<>(itens)); }
    public void remover(int indice) {
        if (itens.get(indice).fixo) throw new IllegalStateException("EDITAR_SERIE");
        itens.remove(indice);
    }
    public void editar(int indice, String tarefa, int inicio, int fim) {
        editar(indice, itens.get(indice).categoria, tarefa, inicio, fim);
    }
    public void editar(int indice, String categoria, String tarefa, int inicio, int fim) {
        Item item = itens.get(indice);
        if (item.fixo && (inicio != item.inicio || fim != item.fim)) throw new IllegalStateException("EDITAR_SERIE");
        itens.set(indice, new Item(item.bloco, categoria, tarefa, inicio, fim, item.fixo, item.concluido));
    }
    public void mover(int de, int para) {
        if (para < 0 || para >= itens.size()) throw new IndexOutOfBoundsException();
        itens.add(para, itens.remove(de));
    }
}
