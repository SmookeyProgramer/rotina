package br.com.rotina.android.telas;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.*;
import br.com.rotina.core.tempo.Periodo;
import br.com.rotina.android.sqlite.Banco;
import java.time.LocalDate;
import java.util.*;

final class Dados {
    final Periodo periodo;
    final Configuracao config;
    final Map<Long, Categoria> categorias = new LinkedHashMap<>();
    final Gerador.Entrada entrada;
    final List<Bloco> blocos;
    final List<Compromisso> series;
    final Organograma plano;
    final Map<Long, Comparacao> comparacao;
    final String anotacao;
    final ListaTarefas lista;
    final List<Tarefa> paraImprimir;
    final Map<LocalDate,String> notas;
    final long revisao;

    Dados(Banco banco, LocalDate data, Periodo.Tipo tipo, Tela tela) {
        config = banco.config();
        periodo = Periodo.contendo(tipo, data, config.primeiroDia);
        entrada = banco.carregar(periodo, Gerador.Modo.REGENERAR);
        for (Categoria c : entrada.categorias) categorias.put(c.id, c);
        blocos = Agenda.projetar(entrada);
        List<Bloco> comReais = new ArrayList<>(blocos);
        for (Bloco b : entrada.blocos)
            if (b.concluido() && b.horario.minutos(periodo) == 0) comReais.add(b);
        plano = entrada.planos.stream().filter(o -> o.periodo.equals(periodo)).findFirst().orElse(null);
        comparacao = Comparacao.porCategoria(periodo, comReais, plano);
        anotacao = tela == Tela.HOJE ? banco.anotacao(data) : "";
        series = tela == Tela.FIXOS ? banco.series() : entrada.fixos;
        revisao = banco.revisao();
        lista = tela == Tela.CHECKLIST
                ? new ListaTarefas(periodo, plano, categorias.values(), banco.tarefas(periodo)) : null;
        paraImprimir = tela == Tela.IMPRIMIR ? banco.tarefasParaImprimir(periodo) : Collections.emptyList();
        notas = tela == Tela.IMPRIMIR ? banco.notas(periodo) : Collections.emptyMap();
    }

    String nome(Bloco bloco) {
        return bloco.titulo.trim().isEmpty() ? categorias.get(bloco.categoria).nome : bloco.titulo;
    }
}
