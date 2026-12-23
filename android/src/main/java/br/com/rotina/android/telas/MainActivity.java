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

import android.os.*;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.content.res.Configuration;
import android.net.Uri;
import androidx.recyclerview.widget.*;
import br.com.rotina.android.databinding.PrincipalBinding;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.*;
import static android.view.ViewGroup.LayoutParams.*;

public final class MainActivity extends Activity {
    PrincipalBinding raiz;
    final List<Supplier<View>> itens = new ArrayList<>();
    private final Properties mensagens = new Properties();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler principal = new Handler(Looper.getMainLooper());
    private Banco banco;
    private Ui ui;
    Dados d;
    Tela tela = HOJE;
    LocalDate dia = LocalDate.now();
    Periodo.Tipo tipo = Periodo.Tipo.DIA;
    boolean ocupada;
    boolean alterado;
    private boolean fechada;
    private Runnable desfazer;
    private Impressao impressao;

    @Override protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        try (Reader r = new InputStreamReader(getResources().openRawResource(R.raw.mensagens), StandardCharsets.UTF_8)) {
            mensagens.load(r);
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
        raiz = PrincipalBinding.inflate(getLayoutInflater());
        setContentView(raiz.getRoot());
        ui = new Ui(this);
        if (estado != null) {
            tela = Tela.valueOf(estado.getString("tela", HOJE.name()));
            dia = LocalDate.ofEpochDay(estado.getLong("dia", dia.toEpochDay()));
            tipo = Periodo.Tipo.valueOf(estado.getString("tipo", tipo.name()));
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            raiz.getRoot().setOnApplyWindowInsetsListener((v, w) -> {
                android.graphics.Insets i = w.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return w;
            });
        }
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::voltar);
        raiz.lista.setLayoutManager(new LinearLayoutManager(this));
        raiz.lista.setItemAnimator(null);
        carregar(false);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("tela", tela.name());
        out.putString("tipo", tipo.name());
        out.putLong("dia", dia.toEpochDay());
        super.onSaveInstanceState(out);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        ajustar(c);
        raiz.getRoot().requestApplyInsets();
    }

    private void ajustar(Configuration c) {
        boolean lateral = c.screenWidthDp >= 580 && c.orientation == Configuration.ORIENTATION_LANDSCAPE
                && raiz.faixa.getChildCount() > 0;
        raiz.conteudo.setOrientation(lateral ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        raiz.faixa.setLayoutParams(new LinearLayout.LayoutParams(lateral ? ui.dp(266) : MATCH_PARENT, WRAP_CONTENT));
        raiz.lista.setLayoutParams(new LinearLayout.LayoutParams(lateral ? 0 : MATCH_PARENT,
                lateral ? MATCH_PARENT : 0, 1));
    }

    @Override protected void onDestroy() {
        fechada = true;
        executor.execute(() -> { if (banco != null) banco.close(); });
        executor.shutdown();
        super.onDestroy();
    }

    @Override public void onBackPressed() { voltar(); }

    private void voltar() {
        if (ocupada) return;
        if (tela == HOJE) finish();
        else ir(HOJE, dia, Periodo.Tipo.DIA);
    }

    String t(String chave, Object... itens) {
        String valor = mensagens.getProperty(chave, mensagens.getProperty("falha"));
        return itens.length == 0 ? valor : String.format(BR, valor, itens);
    }

    void aviso(String texto) { Toast.makeText(this, texto, Toast.LENGTH_LONG).show(); }

    void erro(Throwable ex) {
        if (fechada || isFinishing()) return;
        String msg;
        if (ex instanceof Agenda.Conflito c) msg = t("colisao", c.titulo, DATA.format(c.dia));
        else if (ex instanceof Organograma.Excesso e) msg = t("excesso", tempo(e.minutos));
        else if (ex instanceof java.time.zone.ZoneRulesException) msg = t("FUSO_INVALIDO");
        else if (ex instanceof DateTimeException) msg = t("DATA_INVALIDA");
        else if (ex instanceof android.database.SQLException) msg = t("BANCO");
        else msg = t(String.valueOf(ex.getMessage()));
        AlertDialog.Builder dialogo = new AlertDialog.Builder(this).setTitle(t("erro")).setMessage(msg);
        if (d == null) dialogo.setPositiveButton(t("tentar"), (v,i) -> carregar(false))
                .setNegativeButton(t("fechar"), (v,i) -> finish());
        else dialogo.setPositiveButton(t("fechar"), null);
        dialogo.show();
    }

    <T> void executar(Function<Banco,T> tarefa, Consumer<T> sucesso) {
        if (ocupada || fechada) return;
        ocupada = true;
        raiz.espera.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            try {
                if (banco == null) banco = new Banco(this, "rotina.db");
                T resultado = tarefa.apply(banco);
                principal.post(() -> concluir(() -> sucesso.accept(resultado)));
            } catch (RuntimeException ex) {
                principal.post(() -> concluir(() -> erro(ex)));
            }
        });
    }

    private void concluir(Runnable acao) {
        if (fechada || isFinishing()) return;
        ocupada = false;
        raiz.espera.setVisibility(View.GONE);
        ui.proteger(acao);
    }

    void salvar(Consumer<Banco> operacao) { salvar(operacao, null); }

    void salvar(Consumer<Banco> operacao, Consumer<Banco> inversa) {
        long revisao = d.revisao;
        executar(db -> db.transacao(s -> {
            db.conferir(revisao);
            operacao.accept(db);
            return db.revisao();
        }), nova -> {
            desfazer = inversa == null ? null : () -> {
                if (d.revisao != nova) throw new IllegalStateException("PROPOSTA_DESATUALIZADA");
                salvar(inversa);
            };
            aviso(t("salvo"));
            carregar(true);
        });
    }

    void ir(Tela alvo) {
        LocalDate data = alvo == HOJE ? LocalDate.now() : dia;
        Periodo.Tipo p = alvo == SEMANA ? Periodo.Tipo.SEMANA : alvo == MES ? Periodo.Tipo.MES :
                alvo == HOJE || (alvo == IMPRIMIR && tipo != Periodo.Tipo.SEMANA) ? Periodo.Tipo.DIA : tipo;
        ir(alvo, data, p);
    }

    void ir(Tela alvo, LocalDate data, Periodo.Tipo periodo) {
        if (ocupada) return;
        Runnable mudar = () -> {
            desfazer = null;
            carregar(alvo, data, periodo, false);
        };
        if (alterado) ui.confirmar(t("descartar"), mudar);
        else mudar.run();
    }

    private void carregar(boolean manterPosicao) { carregar(tela, dia, tipo, manterPosicao); }

    private void carregar(Tela alvo, LocalDate data, Periodo.Tipo periodo, boolean manterPosicao) {
        executar(db -> db.transacao(s -> new Dados(db, data, periodo, alvo)), valor -> {
            tela = alvo;
            dia = data;
            tipo = periodo;
            d = valor;
            alterado = false;
            mostrar(manterPosicao);
        });
    }

    private void mostrar(boolean manter) {
        itens.clear();
        raiz.atalhos.removeAllViews();
        raiz.faixa.removeAllViews();
        raiz.acoes.removeAllViews();
        raiz.navegacao.removeAllViews();
        raiz.titulo.setText(t(tela == HOJE && !dia.equals(LocalDate.now()) ? "dia" : tela.name()));
        if (desfazer != null) raiz.atalhos.addView(ui.botao(t("desfazer"), desfazer));
        boolean agenda = tela == HOJE || tela == SEMANA || tela == MES;
        if (agenda || tela == IMPRIMIR || tela == ORGANOGRAMAS || tela == GERAR || tela == CHECKLIST) {
            if (tela != IMPRIMIR) {
                LinearLayout botoes = ui.linha();
                for (Periodo.Tipo p : Periodo.Tipo.values()) {
                    Button b = ui.botao(t(p.name()), () -> ir(agenda ? destino(p) : tela, dia, p));
                    ui.destacar(b, tipo == p);
                    botoes.addView(ui.flex(b));
                }
                raiz.faixa.addView(botoes);
            }
            raiz.faixa.addView(ui.linha(ui.icone(R.drawable.ic_voltar, t("anterior"), () -> passo(-1)),
                    ui.flex(ui.botao(periodo(d.periodo), () -> ui.escolherData(dia, data -> ir(tela, data, tipo)))),
                    ui.icone(R.drawable.ic_avancar, t("proximo"), () -> passo(1))));
        }
        nav("HOJE", R.drawable.ic_hoje, agenda, () -> ir(HOJE));
        nav("plano", R.drawable.ic_plano, tela == ORGANOGRAMAS, () -> ir(ORGANOGRAMAS));
        nav("gerar", R.drawable.ic_gerar, tela == GERAR, () -> ir(GERAR));
        nav("papel", R.drawable.ic_imprimir, tela == IMPRIMIR, () -> ir(IMPRIMIR));
        nav("mais", R.drawable.ic_mais, tela == CATEGORIAS || tela == FIXOS || tela == AJUSTES || tela == CHECKLIST, this::mais);
        ajustar(getResources().getConfiguration());
        switch (tela) {
            case HOJE: case SEMANA: case MES: new Calendario(this).mostrar(); break;
            case CATEGORIAS: case AJUSTES: new Cadastros(this).mostrar(); break;
            case FIXOS: new Fixos(this).mostrar(); break;
            case CHECKLIST: new Tarefas(this).mostrar(); break;
            case ORGANOGRAMAS: case GERAR: new Orcamento(this).mostrar(); break;
            case IMPRIMIR: impressao = new Impressao(this); impressao.mostrar(); break;
        }
        publicar(manter);
    }

    static Tela destino(Periodo.Tipo tipo) {
        return tipo == Periodo.Tipo.DIA ? HOJE : tipo == Periodo.Tipo.SEMANA ? SEMANA : MES;
    }
    private void passo(int n) {
        ir(tela, tipo == Periodo.Tipo.MES ? dia.plusMonths(n) :
                tipo == Periodo.Tipo.SEMANA ? dia.plusWeeks(n) : dia.plusDays(n), tipo);
    }
    private void mais() {
        LinkedHashMap<String,Runnable> itens = new LinkedHashMap<>();
        for (Tela pagina : Tela.values()) itens.put(t(pagina.name()), () -> ir(pagina));
        ui.menu(t("navegar"), itens);
    }
    private void nav(String nome, int desenho, boolean ativa, Runnable acao) {
        Button b = ui.botao(t(nome), acao);
        b.setTextSize(12);
        b.setPadding(0,ui.dp(6),0,ui.dp(6));
        b.setTextColor(ativa ? 0xff91edca : 0xffe1f0ed);
        b.setSelected(ativa);
        Drawable icone = getDrawable(desenho).mutate();
        icone.setTint(b.getCurrentTextColor());
        b.setCompoundDrawablesWithIntrinsicBounds(null, icone, null, null);
        b.setCompoundDrawablePadding(ui.dp(3));
        raiz.navegacao.addView(ui.flex(b));
    }

    void publicar(boolean manter) {
        RecyclerView.LayoutManager lm = raiz.lista.getLayoutManager();
        Parcelable posicao = manter ? lm.onSaveInstanceState() : null;
        raiz.lista.setAdapter(new Lista(new ArrayList<>(itens)));
        if (posicao != null) lm.onRestoreInstanceState(posicao);
        else raiz.lista.scrollToPosition(0);
    }

    private static final class Suporte extends RecyclerView.ViewHolder {
        final FrameLayout area;
        Suporte(FrameLayout area) { super(area); this.area = area; }
    }

    private final class Lista extends RecyclerView.Adapter<Suporte> {
        final List<Supplier<View>> linhas;
        Lista(List<Supplier<View>> linhas) { this.linhas = linhas; }

        @Override public int getItemCount() { return linhas.size(); }
        @Override public Suporte onCreateViewHolder(ViewGroup pai, int tipo) {
            FrameLayout quadro = new FrameLayout(MainActivity.this);
            quadro.setPadding(0, ui.dp(4), 0, ui.dp(5));
            quadro.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            return new Suporte(quadro);
        }
        @Override public void onBindViewHolder(Suporte suporte, int posicao) {
            View v = linhas.get(posicao).get();
            if (v.getParent() instanceof ViewGroup) ((ViewGroup)v.getParent()).removeView(v);
            suporte.area.removeAllViews();
            suporte.area.addView(v, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        }
    }

    @Override protected void onActivityResult(int pedido, int resultado, Intent intent) {
        super.onActivityResult(pedido, resultado, intent);
        if (pedido == Copias.SALVAR || pedido == Copias.ABRIR) {
            if (resultado == RESULT_OK && intent != null && intent.getData() != null)
                new Copias(this).selecionado(pedido, intent.getData());
            return;
        }
        if (pedido != Impressao.SALVAR || resultado != RESULT_OK || intent == null) return;
        Uri destino = intent.getData();
        if (impressao != null && destino != null) impressao.exportar(destino);
        else aviso(t("PDF_ERRO"));
    }

    void restaurado() {
        desfazer = null;
        aviso(t("backupRestaurado"));
        carregar(false);
    }
}
