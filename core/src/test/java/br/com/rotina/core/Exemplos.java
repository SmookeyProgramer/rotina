package br.com.rotina.core;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.tempo.*;
import java.time.LocalDate;
import java.util.*;

final class Exemplos {
    static final LocalDate DIA = LocalDate.of(2026, 12, 21);
    static final Periodo HOJE = new Periodo(Periodo.Tipo.DIA, DIA);
    static final Periodo SEMANA = new Periodo(Periodo.Tipo.SEMANA, DIA);
    static final Categoria ESTUDO = categoria(1, null, null, null, null);
    static final Categoria SONO = categoria(2, 1320, 420, 30, 480);

    static Categoria categoria(long id, Integer inicio, Integer fim, Integer min, Integer max) {
        return new Categoria(id, "Categoria " + id, "#114488", false, inicio, fim, min, max);
    }

    static Bloco bloco(long id, int inicio, int duracao, Bloco.Origem origem) {
        return new Bloco(id, 1, new Intervalo(DIA, inicio, duracao), "Exercícios", "", origem,
                null, false, false, null);
    }

    static Compromisso fixo(long id, int mascara, int inicio, int duracao) {
        return new Compromisso(id, 1, "Aula", mascara, new Compromisso.Horario(inicio, duracao),
                DIA, null, Map.of());
    }

    static Gerador.Entrada entrada(Organograma plano, List<Bloco> blocos, Gerador.Modo modo) {
        return new Gerador.Entrada(plano.periodo, Configuracao.PADRAO, modo, List.of(plano),
                List.of(ESTUDO, SONO), List.of(), blocos, List.of());
    }

    private Exemplos() { }
}
