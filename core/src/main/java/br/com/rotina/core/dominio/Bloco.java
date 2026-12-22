package br.com.rotina.core.dominio;

import br.com.rotina.core.tempo.Intervalo;
import java.util.Comparator;
import java.util.Objects;

public final class Bloco {
    public enum Origem { FIXO, GERADO, MANUAL }
    public static final Comparator<Bloco> ORDEM = Comparator.comparingLong((Bloco b) -> b.horario.de())
            .thenComparingLong(b -> b.categoria).thenComparingLong(b -> b.id);

    /** IDs positivos são persistidos. Os negativos pertencem apenas à simulação. */
    public final long id, categoria;
    public final Intervalo horario;
    public final String titulo, descricao;
    public final Origem origem;
    public final Long compromisso;
    public final boolean editado, travado;
    public final Realizado realizado;

    public Bloco(long id, long categoria, Intervalo horario, String titulo, String descricao, Origem origem,
                 Long compromisso, boolean editado, boolean travado, Realizado realizado) {
        if (categoria <= 0 || id == 0 || (origem == Origem.FIXO) != (compromisso != null)
                || (compromisso != null && compromisso <= 0)) throw new IllegalArgumentException("BLOCO_INVALIDO");
        this.id = id;
        this.categoria = categoria;
        this.horario = Objects.requireNonNull(horario);
        this.titulo = Objects.requireNonNull(titulo);
        this.descricao = Objects.requireNonNull(descricao);
        this.origem = Objects.requireNonNull(origem);
        this.compromisso = compromisso;
        this.editado = editado;
        this.travado = travado;
        this.realizado = realizado;
    }

    public boolean concluido() { return realizado != null; }
    public boolean protegido() { return concluido() || origem != Origem.GERADO || editado || travado; }

    public Bloco concluir(Realizado feito) {
        return new Bloco(id, categoria, horario, titulo, descricao, origem, compromisso, editado, travado,
                Objects.requireNonNull(feito));
    }

    public Bloco travar(boolean valor) {
        return new Bloco(id, categoria, horario, titulo, descricao, origem, compromisso, editado, valor, realizado);
    }

    public Bloco editar(Intervalo novo, String titulo, String descricao) {
        if (origem == Origem.FIXO) throw new IllegalStateException("EDITAR_SERIE");
        return new Bloco(id, categoria, novo, titulo, descricao, origem, null, true, travado, realizado);
    }
}
