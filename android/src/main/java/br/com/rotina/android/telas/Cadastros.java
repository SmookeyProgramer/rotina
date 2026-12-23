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

import br.com.rotina.core.validacao.Regras;
import java.time.format.TextStyle;
import java.util.function.LongSupplier;

final class Cadastros extends Ui {
    private final Dados d;
    Cadastros(MainActivity app) { super(app); d = app.d; }

    void mostrar() {
        if (a.tela == AJUSTES) { ajustes(); return; }
        adicionar(info(t("categoriasDica")));
        a.raiz.acoes.addView(principal(t("novaCategoria"), () -> editar(null)));
        for (Categoria c : d.categorias.values()) adicionar(() -> {
            String janela = c.inicioJanela==null?t("semJanela"):hora(c.inicioJanela)+" – "+hora(c.fimJanela);
            if (c.minimo != null) janela += " · "+t("minimo",tempo(c.minimo));
            if (c.maximo != null) janela += " · "+t("maximo",tempo(c.maximo));
            LinearLayout linha = cartao(linha(ponto(c),flex(titulo(c.nome))),
                    info((c.arquivada?t("arquivada")+" · ":"")+janela),
                    partes(botao(t("editar"), () -> editar(c)),
                            botao(t(c.arquivada?"restaurar":"arquivar"), () -> arquivar(c)),
                            botao(t("excluir"), () -> excluir(c))));
            return linha;
        });
        if (d.categorias.isEmpty()) adicionar(info(t("SEM_CATEGORIA")));
    }

    private void arquivar(Categoria c) {
        Categoria nova = new Categoria(c.id,c.nome,c.cor,!c.arquivada,c.inicioJanela,c.fimJanela,c.minimo,c.maximo);
        Runnable salvar = () -> a.salvar(db -> db.salvarCategoria(nova), db -> db.salvarCategoria(c));
        if (c.arquivada) salvar.run(); else confirmar(t("arquivarDica"),salvar);
    }
    private void excluir(Categoria c) {
        a.executar(db -> db.vinculos(c.id), n -> {
            if (Arrays.stream(n).sum()==0) {
                confirmar(t("perguntaExcluir",c.nome), () -> a.salvar(db -> db.excluirCategoriaSemVinculos(c.id)));
                return;
            }
            AlertDialog.Builder mensagem = new AlertDialog.Builder(a).setTitle(t("COM_VINCULOS"))
                    .setMessage(t("vinculos",c.nome,n[0],n[1],n[2],n[3])).setNegativeButton(t("cancelar"),null);
            if (!c.arquivada) mensagem.setNeutralButton(t("arquivar"),(v,i) -> arquivar(c));
            if (d.categorias.values().stream().anyMatch(x -> !x.arquivada && x.id!=c.id)) {
                mensagem.setPositiveButton(t("reatribuir"),(v,i) -> proteger(() -> {
                    Formulario f = new Formulario(t("destino"));
                    LongSupplier escolha = f.categoria(0,c.id);
                    f.abrir(t("reatribuir"), () -> {
                        long destino = escolha.getAsLong();
                        confirmar(t("moverVinculos",d.categorias.get(destino).nome), () -> a.salvar(db -> {
                            db.reatribuirVinculos(c.id,destino);
                            db.salvarCategoria(c.arquivar());
                        }));
                    });
                }));
            }
            mensagem.show();
        });
    }
    private void editar(Categoria c) {
        Formulario f = new Formulario(t(c==null?"novaCategoria":"editarCategoria"));
        EditText nome = f.entrada(t("nome"),c==null?"":c.nome);
        EditText cor = f.entrada(t("categoriaCor"),c==null?"#21736A":c.cor);
        LinearLayout paleta = linha();
        for (String hex : new String[]{"#21736A","#8C466C","#AB5C12","#445C99","#7A5089"}) {
            Button amostra = botao("", () -> cor.setText(hex));
            amostra.setContentDescription(t("cor")+" "+hex);
            amostra.setBackground(new android.graphics.drawable.InsetDrawable(fundo(Color.parseColor(hex),18),dp(5)));
            paleta.addView(flex(amostra));
        }
        f.incluir(paleta);
        f.incluir(titulo(t("preferencias")));
        EditText ini = f.horaCampo(t("janelaDe"),c==null||c.inicioJanela==null?"":hora(c.inicioJanela));
        EditText fim = f.horaCampo(t("janelaAte"),c==null||c.fimJanela==null?"":hora(c.fimJanela));
        EditText min = f.numeroCampo(t("duracaoMin"),c==null||c.minimo==null?"":c.minimo.toString());
        EditText max = f.numeroCampo(t("duracaoMax"),c==null||c.maximo==null?"":c.maximo.toString());
        f.abrir(t("salvar"), () -> {
            Categoria nova = new Categoria(c==null?Banco.NOVO:c.id,valor(nome),valor(cor),c!=null && c.arquivada,
                    valor(ini).isEmpty()?null:minuto(valor(ini)), valor(fim).isEmpty()?null:minuto(valor(fim)),
                    valor(min).isEmpty()?null:numero(valor(min)), valor(max).isEmpty()?null:numero(valor(max)));
            Regras.validarNome(nova,d.categorias.values());
            a.salvar(db -> db.salvarCategoria(nova),c==null?null:db -> db.salvarCategoria(c));
        });
    }

    private void ajustes() {
        Formulario f = new Formulario(t("calendario"));
        List<Integer> passos = Arrays.asList(5,10,15,30);
        List<String> dias = new ArrayList<>(), minutos = new ArrayList<>();
        for (DayOfWeek dia : DayOfWeek.values()) dias.add(dia.getDisplayName(TextStyle.FULL,BR));
        for (int p : passos) minutos.add(tempo(p));
        Spinner passo = f.escolha(t("granularidade"),minutos,passos.indexOf(d.config.passo));
        Spinner primeiro = f.escolha(t("primeiroDia"),dias,d.config.primeiroDia.getValue()-1);
        f.campos.setPadding(0,0,0,0);
        adicionar(cartao(titulo(t("calendario")), f.campos, info(t("historico")),principal(t("salvar"), () -> {
            Configuracao config = new Configuracao(passos.get(passo.getSelectedItemPosition()),
                    DayOfWeek.of(primeiro.getSelectedItemPosition()+1));
            a.salvar(db -> db.salvarConfiguracao(config),db -> db.salvarConfiguracao(d.config));
        })));
        Copias copias = new Copias(a);
        adicionar(cartao(titulo(t("backup")), info(t("backupDica")),
                principal(t("exportarBackup"), copias::exportar),
                botao(t("importarBackup"), copias::importar)));
        adicionar(cartao(titulo(t("offline")),info(t("privacidade")),info(t("tema")),info(t("tocarlongo"))));
    }
}
