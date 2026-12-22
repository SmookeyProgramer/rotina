package br.com.rotina.core;

import br.com.rotina.core.dominio.Bloco;
import br.com.rotina.core.impressao.*;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static org.junit.jupiter.api.Assertions.*;

class ImpressaoTest {
    private final Checklist layout = new Checklist("»", "Anotações", "Resumo");

    private Rascunho lista(int quantidade) {
        List<Bloco> blocos = new ArrayList<>();
        for (int i = 0; i < quantidade; i++) blocos.add(bloco(i + 1, i * 15, 15, Bloco.Origem.MANUAL));
        return new Rascunho(DIA, blocos, Map.of(1L, ESTUDO));
    }

    @Test void umaEDuasFolhasSemReduzirFonte() {
        assertEquals(1, layout.paginar(lista(29)).size());
        List<Pagina> paginas = layout.paginar(lista(30));
        assertEquals(2, paginas.size());
        for (int i = 0; i < paginas.size(); i++) {
            List<Pagina.Elemento> elementos = paginas.get(i).elementos;
            assertEquals(i == 0 ? 29 : 1, elementos.stream().filter(e -> e.tipo == Pagina.Tipo.CAIXA).count());
            assertTrue(elementos.stream().anyMatch(e -> e.texto.equals("21/12/2026")));
            for (Pagina.Elemento e : elementos) {
                assertTrue(e.x >= 15000 && e.x + e.largura <= 195000);
                assertTrue(e.y >= 15000 && e.y + e.altura <= 282000);
                if (e.tipo == Pagina.Tipo.TEXTO) assertTrue(e.decimosPt >= 100);
            }
        }
    }

    @Test void textoLongoContinuaSemDuplicarCaixa() {
        Rascunho r = lista(1);
        String gigante = "A".repeat(3800);
        r.editar(0, gigante, 0, 15);
        List<Pagina> paginas = layout.paginar(r);
        assertTrue(paginas.size() > 1);
        assertEquals(1, paginas.stream().flatMap(p -> p.elementos.stream()).filter(e -> e.tipo == Pagina.Tipo.CAIXA).count());
        assertEquals(3800, paginas.stream().flatMap(p -> p.elementos.stream()).filter(e -> e.x == 93000)
                .mapToInt(e -> e.texto.length()).sum());
    }

    @Test void rascunhoIndependenteDaAgenda() {
        Bloco a = bloco(1, 60, 60, Bloco.Origem.MANUAL);
        Bloco b = bloco(2, 150, 60, Bloco.Origem.MANUAL);
        Rascunho r = new Rascunho(DIA, List.of(a, b), Map.of(1L, ESTUDO));
        r.mover(0, 1);
        r.remover(0);
        r.editar(0, "Revisão", 90, 120);
        assertEquals("Exercícios", a.titulo);
        assertEquals(60, a.horario.inicio);
        assertEquals(1, r.itens().size());
        assertEquals(1, r.itens().get(0).bloco);
        assertEquals("Revisão", r.itens().get(0).tarefa);
    }

    @Test void caracteresInvalidosNaoSaoSubstituidos() {
        assertEquals("Ação", Checklist.validar("Ac\u0327a\u0303o"));
        Rascunho r = lista(1);
        r.editar(0, "Ler 📚", 0, 15);
        assertThrows(IllegalArgumentException.class, () -> layout.paginar(r));
        assertThrows(IllegalArgumentException.class, () -> Checklist.validar("\u0001"));
    }

    @Test void pdfRepetivelComReferenciasEmBytes() throws IOException {
        Rascunho r = lista(30);
        r.editar(0, "Revisão (ação) \\ 1", 0, 15);
        List<Pagina> paginas = layout.paginar(r);
        ByteArrayOutputStream a = new ByteArrayOutputStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        Pdf.escrever(paginas, a);
        Pdf.escrever(layout.paginar(r), b);
        assertArrayEquals(a.toByteArray(), b.toByteArray());
        String pdf = a.toString(Charset.forName("windows-1252"));
        assertTrue(pdf.startsWith("%PDF-1.4"));
        assertTrue(pdf.contains("Revisão \\(ação\\) \\\\ 1"));
        assertTrue(pdf.contains("/Count 2"));
        int xref = Integer.parseInt(pdf.split("startxref\n")[1].split("\n")[0]);
        String[] tabela = pdf.substring(xref).split("\n");
        assertEquals("xref", tabela[0]);
        assertEquals("0 8", tabela[1]);
        for (int i = 1; i <= 7; i++) {
            int pos = Integer.parseInt(tabela[2 + i].substring(0, 10));
            assertTrue(pdf.startsWith(i + " 0 obj", pos));
        }
        Path exemplo = Paths.get("build", "reports", "checklist-teste.pdf");
        Files.createDirectories(exemplo.getParent());
        Files.write(exemplo, a.toByteArray());
    }
}
