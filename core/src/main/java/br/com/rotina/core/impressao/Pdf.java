package br.com.rotina.core.impressao;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** PDF 1.4 sem estado global, relógio ou metadados de usuário. O chamador fecha o destino. */
public final class Pdf {
    private Pdf() { }

    private static String pontos(int um) {
        long milesimos = (um * 72000L + 12700) / 25400;
        return (milesimos / 1000) + "." + Long.toString(1000 + milesimos % 1000).substring(1);
    }

    private static String literal(String s) {
        return s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
    }

    private static byte[] fluxo(Pagina pagina) {
        StringBuilder s = new StringBuilder("0.5 w\n");
        for (Pagina.Elemento e : pagina.elementos) {
            String x = pontos(e.x), y = pontos(Pagina.ALTURA - e.y);
            switch (e.tipo) {
                case TEXTO:
                    s.append("BT /F1 ").append(e.decimosPt / 10).append('.').append(e.decimosPt % 10)
                            .append(" Tf ").append(x).append(' ').append(y).append(" Td (")
                            .append(literal(e.texto)).append(") Tj ET\n");
                    break;
                case CAIXA:
                    s.append(x).append(' ').append(pontos(Pagina.ALTURA - e.y - e.altura)).append(' ')
                            .append(pontos(e.largura)).append(' ').append(pontos(e.altura)).append(" re S\n");
                    break;
                case LINHA:
                    s.append(x).append(' ').append(y).append(" m ").append(pontos(e.x + e.largura))
                            .append(' ').append(pontos(Pagina.ALTURA - e.y - e.altura)).append(" l S\n");
                    break;
            }
        }
        return s.toString().getBytes(Checklist.WIN_ANSI);
    }

    public static void escrever(List<Pagina> paginas, OutputStream destino) throws IOException {
        if (paginas.isEmpty()) throw new IllegalArgumentException("PDF_VAZIO");
        Escrita pdf = new Escrita(destino);
        pdf.ascii("%PDF-1.4\n");
        pdf.objeto("<< /Type /Catalog /Pages 2 0 R >>");
        StringBuilder filhos = new StringBuilder();
        for (int i = 0; i < paginas.size(); i++) filhos.append(4 + 2 * i).append(" 0 R ");
        pdf.objeto("<< /Type /Pages /Count " + paginas.size() + " /Kids [" + filhos + "] >>");
        pdf.objeto("<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>");
        for (Pagina p : paginas) {
            int conteudo = pdf.posicoes.size() + 2;
            pdf.objeto("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + pontos(Pagina.LARGURA)
                    + " " + pontos(Pagina.ALTURA) + "] /Resources << /Font << /F1 3 0 R >> >> /Contents "
                    + conteudo + " 0 R >>");
            byte[] bytes = fluxo(p);
            pdf.iniciar();
            pdf.ascii("<< /Length " + bytes.length + " >>\nstream\n");
            pdf.gravar(bytes);
            pdf.ascii("endstream\nendobj\n");
        }
        long tabela = pdf.posicao;
        int tamanho = pdf.posicoes.size() + 1;
        pdf.ascii("xref\n0 " + tamanho + "\n0000000000 65535 f \n");
        for (long pos : pdf.posicoes) pdf.ascii(String.format(Locale.ROOT, "%010d 00000 n \n", pos));
        pdf.ascii("trailer\n<< /Size " + tamanho + " /Root 1 0 R >>\nstartxref\n" + tabela + "\n%%EOF\n");
    }

    private static final class Escrita {
        final OutputStream destino;
        final List<Long> posicoes = new ArrayList<>();
        long posicao;
        Escrita(OutputStream destino) { this.destino = destino; }

        void gravar(byte[] bytes) throws IOException {
            destino.write(bytes);
            posicao += bytes.length;
        }
        void ascii(String s) throws IOException { gravar(s.getBytes(StandardCharsets.US_ASCII)); }
        void iniciar() throws IOException {
            posicoes.add(posicao);
            ascii(posicoes.size() + " 0 obj\n");
        }
        void objeto(String s) throws IOException {
            iniciar();
            ascii(s + "\nendobj\n");
        }
    }
}
