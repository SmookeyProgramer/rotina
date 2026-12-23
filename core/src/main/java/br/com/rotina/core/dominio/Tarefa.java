package br.com.rotina.core.dominio;

import br.com.rotina.core.tempo.Periodo;
import java.time.LocalDate;
import java.util.Objects;

/** A data opcional associa a tarefa a uma folha diária, sem ocupar horário. */
public final class Tarefa {
    public enum Icone {
        NENHUM(""), DESTAQUE("*"), PRIORIDADE("!"), ACAO(">"), CONTATO("@"), EXTRA("+");
        public final String sinal;
        Icone(String sinal) { this.sinal = sinal; }
    }

    public final long id, categoria;
    public final Periodo periodo;
    public final LocalDate dia;
    public final String titulo, nota;
    public final Icone icone;
    public final Integer minutos;
    public final boolean concluida;

    /** Zero identifica uma nova tarefa ou uma tarefa avulsa, conforme o campo. */
    public Tarefa(long id, Periodo periodo, long categoria, LocalDate dia, String titulo, String nota,
                  Icone icone, Integer minutos, boolean concluida) {
        if (id < 0 || categoria < 0 || titulo.trim().isEmpty()) throw new IllegalArgumentException("TAREFA_INVALIDA");
        if (dia != null && !periodo.contem(dia)) throw new IllegalArgumentException("TAREFA_DATA");
        if (minutos != null && (minutos < 1 || minutos > periodo.minutos()))
            throw new IllegalArgumentException("TAREFA_TEMPO");
        this.id = id;
        this.periodo = periodo;
        this.categoria = categoria;
        this.dia = periodo.tipo == Periodo.Tipo.DIA ? periodo.inicio : dia;
        this.titulo = titulo.trim();
        this.nota = nota.trim();
        this.icone = Objects.requireNonNull(icone);
        this.minutos = minutos;
        this.concluida = concluida;
    }

    public Tarefa alternar() {
        return new Tarefa(id, periodo, categoria, dia, titulo, nota, icone, minutos, !concluida);
    }

    public String identificacao() {
        return icone == Icone.NENHUM ? titulo : "[" + icone.sinal + "] " + titulo;
    }

    public static Integer duracao(String entrada) {
        String valor = entrada.trim();
        if (valor.isEmpty()) return null;
        if (valor.matches("[0-9]{1,5}")) return Integer.valueOf(valor);
        if (valor.matches("[0-9]{1,3}:[0-5][0-9]")) {
            int i = valor.indexOf(':');
            return Integer.parseInt(valor.substring(0,i)) * 60 + Integer.parseInt(valor.substring(i + 1));
        }
        throw new IllegalArgumentException("TAREFA_TEMPO");
    }
}
