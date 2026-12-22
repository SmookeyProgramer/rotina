package br.com.rotina.android.telas;

import android.os.*;
import android.print.*;
import br.com.rotina.core.impressao.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

final class Documento extends PrintDocumentAdapter {
    private final String nome, papel, falha;
    private final List<Pagina> paginas;
    private final ExecutorService escrita = Executors.newSingleThreadExecutor();
    private final Handler principal = new Handler(Looper.getMainLooper());

    Documento(String nome, List<Pagina> paginas, String papel, String falha) {
        this.nome = nome;
        this.paginas = new ArrayList<>(paginas);
        this.papel = papel;
        this.falha = falha;
    }

    @Override public void onLayout(PrintAttributes anterior, PrintAttributes atual, CancellationSignal sinal,
                                   LayoutResultCallback retorno, Bundle extras) {
        if (sinal.isCanceled()) { retorno.onLayoutCancelled(); return; }
        PrintAttributes.MediaSize formato = atual.getMediaSize();
        PrintAttributes.MediaSize a4 = PrintAttributes.MediaSize.ISO_A4;
        if (formato==null || Math.abs(formato.getWidthMils()-a4.getWidthMils())>5
                || Math.abs(formato.getHeightMils()-a4.getHeightMils())>5) {
            retorno.onLayoutFailed(papel);
            return;
        }
        PrintDocumentInfo info = new PrintDocumentInfo.Builder(nome)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(paginas.size()).build();
        retorno.onLayoutFinished(info,!atual.equals(anterior));
    }

    @Override public void onWrite(PageRange[] pedido, ParcelFileDescriptor destino, CancellationSignal sinal,
                                  WriteResultCallback retorno) {
        escrita.execute(() -> {
            List<Pagina> selecao = new ArrayList<>();
            List<PageRange> escritas = new ArrayList<>();
            try (OutputStream saida = new ParcelFileDescriptor.AutoCloseOutputStream(destino)) {
                Selecao selecaoOuTudo = new Selecao(paginas.size());
                for (PageRange faixa : pedido) selecaoOuTudo.incluir(faixa.getStart(),faixa.getEnd());
                for (int[] trecho : selecaoOuTudo.faixas()) {
                    if (sinal.isCanceled()) break;
                    selecao.addAll(paginas.subList(trecho[0],trecho[1]+1));
                    escritas.add(new PageRange(trecho[0],trecho[1]));
                }
                if (!sinal.isCanceled()) Pdf.escrever(selecao,saida);
            } catch (IOException | RuntimeException e) {
                principal.post(() -> {
                    if (sinal.isCanceled()) retorno.onWriteCancelled(); else retorno.onWriteFailed(falha);
                });
                return;
            }
            principal.post(() -> {
                if (sinal.isCanceled()) retorno.onWriteCancelled();
                else retorno.onWriteFinished(escritas.toArray(new PageRange[0]));
            });
        });
    }
    @Override public void onFinish() { escrita.shutdown(); }
}
