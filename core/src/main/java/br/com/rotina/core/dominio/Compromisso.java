package br.com.rotina.core.dominio;

import br.com.rotina.core.tempo.Intervalo;
import java.time.LocalDate;
import java.util.*;

public final class Compromisso {
    public static final class Horario {
        public final int inicio, duracao;
        public Horario(int inicio, int duracao) {
            if (inicio < 0 || inicio >= 1440 || duracao < 1 || duracao > 1440)
                throw new IllegalArgumentException("HORARIO_INVALIDO");
            this.inicio = inicio;
            this.duracao = duracao;
        }
    }

    public final long id, categoria;
    public final String titulo;
    public final int mascara;
    public final Horario padrao;
    public final LocalDate desde, ate;
    public final Repeticao repeticao;
    /** Uma chave presente com valor nulo cancela a ocorrência. */
    public final Map<LocalDate, Horario> excecoes;

    public Compromisso(long id, long categoria, String titulo, int mascara, Horario padrao,
                       LocalDate desde, LocalDate ate, Map<LocalDate, Horario> excecoes) {
        this(id, categoria, titulo, mascara, padrao, desde, ate, excecoes,
                new Repeticao(Repeticao.Unidade.SEMANA, 1, desde));
    }

    public Compromisso(long id, long categoria, String titulo, int mascara, Horario padrao,
                       LocalDate desde, LocalDate ate, Map<LocalDate, Horario> excecoes, Repeticao repeticao) {
        this.repeticao = Objects.requireNonNull(repeticao);
        if (repeticao.unidade != Repeticao.Unidade.SEMANA) mascara = 127;
        if (id <= 0 || categoria <= 0 || titulo.trim().isEmpty() || mascara < 1 || mascara > 127 ||
                repeticao.referencia.isAfter(desde) || (ate != null && ate.isBefore(desde)))
            throw new IllegalArgumentException("FIXO_INVALIDO");
        this.id = id;
        this.categoria = categoria;
        this.titulo = titulo;
        this.mascara = mascara;
        this.padrao = Objects.requireNonNull(padrao);
        this.desde = Objects.requireNonNull(desde);
        this.ate = ate;
        this.excecoes = Collections.unmodifiableMap(new TreeMap<>(excecoes));
        for (LocalDate data : excecoes.keySet())
            if (!previsto(data)) throw new IllegalArgumentException("EXCECAO_FORA_DA_SERIE");
    }

    public boolean previsto(LocalDate dia) {
        return dia.equals(proximaPrevista(dia));
    }

    public LocalDate proximaPrevista(LocalDate aPartir) {
        LocalDate dia = repeticao.proxima(aPartir.isBefore(desde) ? desde : aPartir, mascara);
        return dia.getYear() > 9999 || (ate != null && dia.isAfter(ate)) ? null : dia;
    }

    public LocalDate proximaOcorrencia(LocalDate aPartir) {
        LocalDate dia = proximaPrevista(aPartir);
        while (dia != null && excecoes.containsKey(dia) && excecoes.get(dia) == null)
            dia = proximaPrevista(dia.plusDays(1));
        return dia;
    }

    public Intervalo ocorrencia(LocalDate dia) {
        if (!previsto(dia)) return null;
        Horario h = excecoes.getOrDefault(dia, padrao);
        return h == null ? null : new Intervalo(dia, h.inicio, h.duracao);
    }
}
