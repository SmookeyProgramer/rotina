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

import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.util.TypedValue;
import java.util.function.*;
import static android.view.ViewGroup.LayoutParams.*;

class Ui {
    final MainActivity a;
    Ui(MainActivity app) { a = app; }

    int dp(int n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
    int cor(int id) { return a.getColor(id); }
    String t(String chave, Object... args) { return a.t(chave, args); }
    void proteger(Runnable acao) {
        try { acao.run(); } catch (RuntimeException ex) { a.erro(ex); }
    }

    GradientDrawable fundo(int cor, int raio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor);
        g.setCornerRadius(dp(raio));
        return g;
    }
    LinearLayout coluna(View... filhos) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        for (View v : filhos) c.addView(v);
        return c;
    }
    LinearLayout cartao(View... filhos) {
        LinearLayout c = coluna(filhos);
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable g = fundo(cor(R.color.cartao), 18);
        g.setStroke(dp(1), cor(R.color.borda));
        c.setBackground(g);
        return c;
    }
    LinearLayout linha(View... filhos) {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBaselineAligned(false);
        for (View v : filhos) l.addView(v);
        return l;
    }
    <T extends View> T flex(T v) {
        v.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        return v;
    }
    LinearLayout partes(View... filhos) {
        for (View v : filhos) flex(v);
        return linha(filhos);
    }
    TextView texto(String valor, int tamanho, boolean forte, int cor) {
        TextView v = new TextView(a);
        v.setText(valor);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, tamanho);
        v.setTextColor(cor);
        if (forte) v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(3), 0, dp(3));
        return v;
    }
    TextView titulo(String s) { return texto(s, 18, true, cor(R.color.tinta)); }
    TextView info(String s) { return texto(s, 14, false, cor(R.color.secundaria)); }
    TextView alerta(String s) { return texto(s, 15, true, cor(R.color.alerta)); }
    View ponto(Categoria c) {
        View ponto = new View(a);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(12), dp(12));
        p.setMarginEnd(dp(10));
        ponto.setLayoutParams(p);
        ponto.setBackground(fundo(Color.parseColor(c.cor), 6));
        return ponto;
    }
    void clique(View v, Runnable acao) {
        v.setMinimumWidth(dp(48));
        v.setMinimumHeight(dp(48));
        v.setFocusable(true);
        v.setOnClickListener(x -> { if (!a.ocupada) proteger(acao); });
    }
    Button botao(String s, Runnable acao) {
        Button b = new Button(a, null, android.R.attr.borderlessButtonStyle);
        b.setAllCaps(false);
        b.setText(s);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(cor(R.color.realce));
        b.setPadding(dp(8), dp(4), dp(8), dp(4));
        b.setMinWidth(dp(48));
        b.setMinHeight(dp(48));
        clique(b, acao);
        return b;
    }
    void destacar(Button b, boolean ativo) {
        b.setTextColor(ativo ? Color.WHITE : cor(R.color.realce));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35000000),
                fundo(cor(ativo ? R.color.acao : R.color.palido), 13), null));
        b.setSelected(ativo);
    }
    Button principal(String s, Runnable acao) {
        Button b = botao(s, acao);
        destacar(b, true);
        b.setSelected(false);
        return b;
    }
    ImageButton icone(int desenho, String descricao, Runnable acao) {
        ImageButton b = new ImageButton(a, null, android.R.attr.borderlessButtonStyle);
        b.setImageResource(desenho);
        b.setImageTintList(ColorStateList.valueOf(cor(R.color.realce)));
        b.setContentDescription(descricao);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        clique(b, acao);
        return b;
    }
    void adicionar(Supplier<View> criar) { a.itens.add(criar); }
    void adicionar(View v) { adicionar(() -> v); }
    void confirmar(String pergunta, Runnable acao) {
        new AlertDialog.Builder(a).setMessage(pergunta)
                .setNegativeButton(t("cancelar"), null)
                .setPositiveButton(t("confirmar"), (d, i) -> proteger(acao)).show();
    }
    void menu(String nome, LinkedHashMap<String, Runnable> opcoes) {
        String[] itens = opcoes.keySet().toArray(new String[0]);
        new AlertDialog.Builder(a).setTitle(nome).setItems(itens,
                (dialogo, i) -> proteger(opcoes.get(itens[i]))).show();
    }
    void escolherData(LocalDate inicial, Consumer<LocalDate> acao) {
        new DatePickerDialog(a, (v, ano, mes, dia) -> proteger(() -> acao.accept(
                LocalDate.of(ano, mes + 1, dia))), inicial.getYear(), inicial.getMonthValue()-1,
                inicial.getDayOfMonth()).show();
    }
    String valor(EditText e) { return e.getText().toString().trim(); }
    void observar(EditText e, Runnable atualizar) {
        e.addTextChangedListener(new android.text.TextWatcher() {
            private String anterior;
            private boolean mudou;
            @Override public void beforeTextChanged(CharSequence s, int i, int n, int p) {
                anterior = s.toString();
            }
            @Override public void onTextChanged(CharSequence s, int i, int n, int p) {
                mudou = !anterior.contentEquals(s);
            }
            @Override public void afterTextChanged(android.text.Editable e) {
                if (mudou) atualizar.run();
            }
        });
    }
    final class Formulario {
        final LinearLayout campos = coluna();
        final String nome;
        Formulario(String titulo) {
            this.nome = titulo;
            campos.setPadding(dp(20), dp(8), dp(20), dp(8));
        }
        void incluir(View v) { campos.addView(v); }
        void campo(String nome, View v) {
            v.setId(View.generateViewId());
            TextView label = info(nome);
            label.setLabelFor(v.getId());
            incluir(label);
            v.setMinimumHeight(dp(48));
            incluir(v);
        }
        EditText entrada(String nome, String texto) {
            EditText e = new EditText(a);
            e.setSingleLine(true);
            e.setText(texto);
            campo(nome, e);
            return e;
        }
        EditText numeroCampo(String nome, String texto) {
            EditText e = entrada(nome, texto);
            e.setInputType(InputType.TYPE_CLASS_NUMBER);
            return e;
        }
        EditText horaCampo(String nome, String texto) {
            EditText e = entrada(nome, texto);
            e.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
            e.setHint("HH:mm");
            return e;
        }
        EditText dataCampo(String nome, LocalDate dia) {
            EditText e = entrada(nome, dia == null ? "" : DATA.format(dia));
            e.setHint(t("formatoData"));
            e.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
            LinearLayout grupo = linha();
            campos.removeView(e);
            grupo.addView(flex(e));
            grupo.addView(icone(R.drawable.ic_hoje, t("escolherData"), () ->
                    escolherData(dia == null ? a.dia : dia, d -> e.setText(DATA.format(d)))));
            incluir(grupo);
            return e;
        }
        CheckBox caixa(String nome, boolean marcado) {
            CheckBox c = new CheckBox(a);
            c.setText(nome);
            c.setChecked(marcado);
            c.setMinHeight(dp(48));
            incluir(c);
            return c;
        }
        Spinner escolha(String nome, List<String> opcoes, int selecionado) {
            Spinner s = new Spinner(a);
            ArrayAdapter<String> valores = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, opcoes);
            valores.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            s.setAdapter(valores);
            s.setSelection(selecionado);
            campo(nome, s);
            return s;
        }
        LongSupplier categoria(long id, long ignorar) {
            List<String> nomes = new ArrayList<>();
            List<Long> ids = new ArrayList<>();
            for (Categoria c : a.d.categorias.values()) {
                if ((c.arquivada && id != c.id) || c.id == ignorar) continue;
                ids.add(c.id);
                nomes.add(c.nome);
            }
            if (ids.isEmpty()) throw new IllegalArgumentException("SEM_CATEGORIA");
            Spinner s = escolha(t("categoria"), nomes, Math.max(0, ids.indexOf(id)));
            return () -> ids.get(s.getSelectedItemPosition());
        }
        void abrir(String rotulo, Runnable salvar) {
            ScrollView scroll = new ScrollView(a);
            scroll.addView(campos);
            AlertDialog modal = new AlertDialog.Builder(a).setTitle(nome).setView(scroll)
                    .setNegativeButton(t("cancelar"), null).setPositiveButton(rotulo, null).create();
            modal.setOnShowListener(x -> modal.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (a.ocupada) return;
                proteger(() -> {
                    salvar.run();
                    modal.dismiss();
                });
            }));
            modal.show();
        }
    }
}
