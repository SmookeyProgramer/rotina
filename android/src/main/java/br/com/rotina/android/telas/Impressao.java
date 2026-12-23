package br.com.rotina.android.telas;

import android.app.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import br.com.rotina.android.R;
import br.com.rotina.android.sqlite.Banco;
import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.*;
import java.time.*;
import java.util.*;
import static br.com.rotina.android.telas.Tela.*;
import static br.com.rotina.android.telas.Textos.*;

import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.print.*;
import br.com.rotina.core.impressao.*;
import java.io.*;

final class Impressao extends Ui {
    static final int SALVAR = 104;
    private final Dados d;
    private final Rascunho rascunho;
    private final boolean semanal;
    private List<Pagina> paginas = Collections.emptyList();
    private List<Pagina> paraExportar;
    private int pagina;

    Impressao(MainActivity app) {
        super(app);
        d = a.d;
        rascunho = new Rascunho(a.dia,d.blocos,d.categorias);
        semanal = d.periodo.tipo == Periodo.Tipo.SEMANA;
    }

    void mostrar() {
        a.itens.clear();
        a.raiz.acoes.removeAllViews();
        try {
            paginas = new PlanejamentoImpresso(this::t).montar(d.periodo, d.plano, d.categorias, d.blocos,
                    rascunho, d.paraImprimir, d.notas);
            pagina = Math.min(pagina,paginas.size()-1);
        } catch (IllegalArgumentException e) {
            paginas = Collections.emptyList();
            adicionar(alerta(t("FORA_WINANSI")));
        }
        adicionar(partes(botao(t("hojeImpressao"), () -> a.ir(IMPRIMIR,LocalDate.now(),Periodo.Tipo.DIA)),
                botao(t("dataImpressao"), () -> escolherData(a.dia, data -> a.ir(IMPRIMIR,data,Periodo.Tipo.DIA))),
                botao(t("semanaImpressao"), () -> escolherData(a.dia, data -> a.ir(IMPRIMIR,data,Periodo.Tipo.SEMANA)))));
        adicionar(cartao(titulo(t(semanal ? "semanaImpressao" : "rascunho")),
                info(t(semanal ? "semanaDica" : "somente")), info(t("itensImpressao", d.paraImprimir.size())),
                info(d.plano==null?t("semCotaFolha"):
                t("totalPlano",tempo(d.periodo.minutos()-d.plano.livre),tempo(d.plano.livre)))));
        if (!paginas.isEmpty()) {
            Folha previa = new Folha(a,paginas.get(pagina));
            previa.setContentDescription(t("previaAcessivel"));
            clique(previa,this::ampliar);
            Button anterior = botao("‹", () -> mudar(-1)), proxima = botao("›", () -> mudar(1));
            anterior.setContentDescription(t("anterior"));
            proxima.setContentDescription(t("proximo"));
            anterior.setEnabled(pagina>0);
            proxima.setEnabled(pagina+1<paginas.size());
            adicionar(cartao(linha(anterior,flex(botao(t("pagina",pagina+1,paginas.size()),this::ampliar)),proxima),previa));
            a.raiz.acoes.addView(partes(botao(t("imprimir"),this::imprimir),principal(t("salvarPdf"),this::selecionar)));
        }
        if (semanal) return;
        if (a.alterado) adicionar(botao(t("aplicarProposta"),this::aplicar));
        List<Rascunho.Item> itens = rascunho.itens();
        if (itens.isEmpty()) adicionar(info(t("semBlocos")));
        for (int pos=0;pos<itens.size();pos++) {
            int i=pos;
            Rascunho.Item item=itens.get(i);
            adicionar(() -> {
                Button subir = botao("↑", () -> mover(i,-1)), descer = botao("↓", () -> mover(i,1));
                subir.setContentDescription(t("subir"));
                descer.setContentDescription(t("descer"));
                subir.setEnabled(i>0);
                descer.setEnabled(i+1<itens.size());
                Button remover = botao(t("remover"), () -> confirmar(t("removerRascunho"), () -> {
                    rascunho.remover(i);
                    atualizar();
                }));
                remover.setEnabled(!item.fixo);
                return cartao(titulo(item.categoria + (item.fixo ? " · " + t("fixo") : "")),
                        info(hora(item.inicio)+" – "+hora(item.fim)),info(item.tarefa),
                        linha(subir,descer,flex(botao(t("editar"), () -> editar(i,item))),
                                flex(remover)));
            });
        }
    }
    private void ampliar() {
        HorizontalScrollView lado = new HorizontalScrollView(a);
        ScrollView rolar = new ScrollView(a);
        Folha folha = new Folha(a,paginas.get(pagina));
        folha.setContentDescription(t("previaAcessivel"));
        int largura = Math.max(dp(720),a.getResources().getDisplayMetrics().widthPixels);
        lado.addView(folha,new FrameLayout.LayoutParams(largura,ViewGroup.LayoutParams.WRAP_CONTENT));
        rolar.addView(lado);
        new AlertDialog.Builder(a).setTitle(t("previa")).setView(rolar).setPositiveButton(t("fechar"),null).show();
    }
    private void mudar(int delta) {
        pagina += delta;
        mostrar();
        a.publicar(true);
    }
    private void mover(int i, int delta) {
        rascunho.mover(i,i+delta);
        atualizar();
    }
    private void atualizar() {
        a.alterado = true;
        mostrar();
        a.publicar(true);
    }
    private void editar(int i, Rascunho.Item item) {
        Formulario f = new Formulario(t("editarRascunho"));
        EditText titulo = f.entrada(t("titulo"),item.tarefa);
        EditText categoria = f.entrada(t("nomeImpresso"),item.categoria);
        EditText de = f.horaCampo(t("inicio"),hora(item.inicio));
        EditText ate = f.horaCampo(t("fim"),hora(item.fim));
        de.setEnabled(!item.fixo);
        ate.setEnabled(!item.fixo);
        f.abrir(t("aplicar"), () -> {
            String cat = Checklist.validar(valor(categoria));
            if (cat.isEmpty()) throw new IllegalArgumentException("CATEGORIA_INVALIDA");
            rascunho.editar(i,cat,Checklist.validar(valor(titulo)),minuto(valor(de)),
                    valor(ate).equals("24:00")?1440:minuto(valor(ate)));
            atualizar();
        });
    }
    private void aplicar() {
        Agenda.Alteracoes mudancas = new Agenda.Alteracoes(rascunho,d.blocos,d.config.passo);
        confirmar(t("confirmarRascunho",mudancas.editar.size(),mudancas.remover.size()), () ->
                a.salvar(db -> {
                    mudancas.remover.forEach(db::remover);
                    mudancas.editar.forEach(db::editar);
                }));
    }
    private String nome() { return t(semanal ? "nomeSemana" : "nomePdf", d.periodo.inicio); }

    private void selecionar() {
        Intent criar = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf").putExtra(Intent.EXTRA_TITLE,nome());
        paraExportar = paginas;
        try { a.startActivityForResult(criar,SALVAR); }
        catch (ActivityNotFoundException e) { throw new IllegalStateException("semAplicativo",e); }
    }

    void exportar(Uri destino) {
        if (paraExportar==null) { a.aviso(t("PDF_ERRO")); return; }
        List<Pagina> copia = paraExportar;
        paraExportar = null;
        a.executar(db -> {
            try (OutputStream arquivo = a.getContentResolver().openOutputStream(destino,"wt")) {
                if (arquivo==null) throw new IOException();
                Pdf.escrever(copia,arquivo);
                return true;
            } catch (IOException | SecurityException e) { throw new IllegalStateException("PDF_ERRO",e); }
        }, ok -> a.aviso(t("salvoPdf")));
    }

    private void imprimir() {
        PrintManager sistema = a.getSystemService(PrintManager.class);
        if (sistema==null) throw new IllegalStateException("SEM_IMPRESSORA");
        PrintAttributes atributos = new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build();
        sistema.print(nome(),new Documento(nome(),paginas,t("printA4"),t("IMPRESSAO_ERRO")),atributos);
    }
}
