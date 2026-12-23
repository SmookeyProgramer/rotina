package br.com.rotina.core;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.impressao.*;
import br.com.rotina.core.tempo.Periodo;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static org.junit.jupiter.api.Assertions.*;

class TarefaTest {
    @Test void aceitaMinutosOuHorasSemLimitarASemanaAUmDia() {
        assertEquals(90,Tarefa.duracao("1:30"));
        assertEquals(1560,Tarefa.duracao("26:00"));
        assertEquals(45,Tarefa.duracao("45"));
        assertNull(Tarefa.duracao(" "));
        assertThrows(IllegalArgumentException.class, () -> Tarefa.duracao("1:60"));
        assertThrows(IllegalArgumentException.class, () -> Tarefa.duracao("-30"));
        assertThrows(IllegalArgumentException.class, () -> new Tarefa(0,HOJE,1,null,"Teste","",
                Tarefa.Icone.ACAO,1441,false));
    }

    @Test void recusaDataForaDoPeriodoETituloVazio() {
        Periodo p = new Periodo(Periodo.Tipo.SEMANA,DIA);
        assertThrows(IllegalArgumentException.class, () -> new Tarefa(0,p,0,p.fim(),"Teste","",
                Tarefa.Icone.NENHUM,null,false));
        assertThrows(IllegalArgumentException.class, () -> new Tarefa(0,p,0,null," ","",
                Tarefa.Icone.NENHUM,null,false));
    }

    @Test void fixoNaoPodeSerRemovidoOuDeslocadoNaRevisao() {
        Bloco fixo = new Bloco(1,1,new br.com.rotina.core.tempo.Intervalo(DIA,600,60),"Série","",
                Bloco.Origem.FIXO,3L,false,false,null);
        Rascunho r = new Rascunho(DIA,List.of(fixo),Map.of(1L,ESTUDO));
        assertThrows(IllegalStateException.class, () -> r.remover(0));
        assertThrows(IllegalStateException.class, () -> r.editar(0,"Série",600,700));
        assertEquals(660,r.itens().get(0).fim);
    }

    @Test void notasLongasQuebramPaginaSemRepetirAMarcacao() {
        Tarefa item = new Tarefa(1,HOJE,1,null,"Ler","Linha\n".repeat(120)+"Fim",
                Tarefa.Icone.DESTAQUE,null,true);
        var paginas = new PlanejamentoImpresso(s -> s).montar(HOJE,null,Map.of(1L,ESTUDO),List.of(),
                new Rascunho(DIA,List.of(),Map.of()),List.of(item),Map.of());
        assertTrue(paginas.size()>=3);
        var elementos = paginas.stream().flatMap(p -> p.elementos.stream()).toList();
        assertEquals(1,elementos.stream().filter(e -> e.tipo == Pagina.Tipo.CAIXA).count());
        assertEquals(2,elementos.stream().filter(e -> e.tipo == Pagina.Tipo.LINHA && e.altura!=0).count());
        assertTrue(elementos.stream().anyMatch(e -> e.texto.equals("Fim")));
        assertTrue(elementos.stream().allMatch(e -> e.y <= 282000 && e.x + e.largura <= 195000));
    }
}
