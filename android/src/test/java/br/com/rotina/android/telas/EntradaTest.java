package br.com.rotina.android.telas;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.android.telas.Textos.*;
import static org.junit.jupiter.api.Assertions.*;

class EntradaTest {
    @Test void formatosBrasileirosEIntervaloCivil() {
        assertEquals(LocalDate.of(2028,2,29),lerData("29/02/2028"));
        assertThrows(DateTimeException.class, () -> lerData("29/02/2027"));
        assertEquals(1439,minuto("23:59"));
        assertEquals(0,minuto("0:00"));
        assertThrows(IllegalArgumentException.class, () -> minuto("24:00"));
        assertThrows(IllegalArgumentException.class, () -> minuto("12:60"));
        assertThrows(IllegalArgumentException.class, () -> minuto("11:2"));
    }

    @Test void saldoMantemOSinalNosMinutosENosPercentuais() {
        assertEquals("−1h05",tempo(-65));
        assertEquals("−0,5%",percentual(-5));
        assertEquals("0 min",tempo(0));
        assertThrows(IllegalArgumentException.class, () -> numero("-15"));
        assertThrows(IllegalArgumentException.class, () -> numero("2,5"));
    }

    @Test void imprimirSoSegundaPagina() {
        Selecao s = new Selecao(2);
        s.incluir(1,1);
        assertEquals(1,s.faixas().size());
        assertArrayEquals(new int[]{1,1},s.faixas().get(0));
    }

    @Test void imprimirTudoSemEstourarInteiro() {
        Selecao s = new Selecao(3);
        s.incluir(0,Integer.MAX_VALUE);
        assertEquals(1,s.faixas().size());
        assertArrayEquals(new int[]{0,2},s.faixas().get(0));
    }

    @Test void reunirPedidosSemDuplicarOuImprimirForaDaLista() {
        Selecao s = new Selecao(6);
        s.incluir(4,8);
        s.incluir(1,1);
        s.incluir(7,12);
        s.incluir(0,2);
        List<int[]> faixas = s.faixas();
        assertEquals(2,faixas.size());
        assertArrayEquals(new int[]{0,2},faixas.get(0));
        assertArrayEquals(new int[]{4,5},faixas.get(1));
    }
}
