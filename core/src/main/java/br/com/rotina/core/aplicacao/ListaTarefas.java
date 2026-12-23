package br.com.rotina.core.aplicacao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Periodo;
import java.util.*;

/** As cotas continuam no organograma. As durações aqui são apenas o detalhamento. */
public final class ListaTarefas {
    public static final class Grupo {
        public final Categoria categoria;
        public final List<Tarefa> tarefas;
        public final Integer cota;
        public final long atribuido;
        public final int feitas;

        private Grupo(Categoria categoria, Organograma plano, List<Tarefa> itens) {
            this.categoria = categoria;
            this.tarefas = Collections.unmodifiableList(itens);
            this.cota = categoria == null || plano == null ? null : plano.cotas.get(categoria.id);
            long soma = 0;
            int marcadas = 0;
            for (Tarefa tarefa : itens) {
                if (tarefa.minutos != null) soma += tarefa.minutos;
                if (tarefa.concluida) marcadas++;
            }
            atribuido = soma;
            feitas = marcadas;
        }

        public long id() { return categoria == null ? 0 : categoria.id; }
    }

    public final List<Grupo> grupos;
    public final int total;
    public final int feitas;

    public ListaTarefas(Periodo periodo, Organograma plano, Collection<Categoria> categorias, List<Tarefa> itens) {
        Map<Long,List<Tarefa>> mapa = new HashMap<>();
        int marcadas = 0;
        for (Tarefa tarefa : itens) {
            if (!periodo.equals(tarefa.periodo)) throw new IllegalArgumentException("TAREFA_DATA");
            mapa.computeIfAbsent(tarefa.categoria, k -> new ArrayList<>()).add(tarefa);
            if (tarefa.concluida) marcadas++;
        }
        List<Grupo> resultado = new ArrayList<>();
        for (Categoria c : categorias) {
            Grupo grupo = new Grupo(c, plano, mapa.getOrDefault(c.id, Collections.emptyList()));
            if (!c.arquivada || grupo.cota != null || !grupo.tarefas.isEmpty()) resultado.add(grupo);
        }
        resultado.sort(Comparator.comparing(g -> g.cota == null));
        resultado.add(new Grupo(null, plano, mapa.getOrDefault(0L, Collections.emptyList())));
        grupos = Collections.unmodifiableList(resultado);
        total = itens.size();
        feitas = marcadas;
    }
}
