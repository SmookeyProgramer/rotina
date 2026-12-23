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

import java.time.format.TextStyle;
import java.util.function.LongSupplier;

final class Fixos extends Ui {
    private final Dados d;
    Fixos(MainActivity app) { super(app); d=app.d; }

    void mostrar() {
        a.raiz.acoes.addView(principal(t("novoFixo"), () -> editar(null)));
        if (d.series.isEmpty()) adicionar(cartao(titulo(t("vazioFixo")),info(t("exemploFixo"))));
        else adicionar(info(t("fixosDica")));
        for (Compromisso c : d.series) adicionar(() -> {
            Categoria cat = d.categorias.get(c.categoria);
            LocalDate hoje = LocalDate.now();
            LinearLayout caixa = cartao(linha(ponto(cat),flex(titulo(c.titulo))),
                    info(cat.nome+" · "+faixa(new Intervalo(c.desde,c.padrao.inicio,c.padrao.duracao))),
                    info(frequencia(c)),info(DATA.format(c.desde)+" – "+(c.ate==null?t("semFim"):DATA.format(c.ate))),
                    info(t("excecoes",c.excecoes.size())));
            if (c.ate!=null && c.ate.isBefore(hoje)) caixa.addView(info(t("encerrado")));
            else {
                caixa.addView(info(proximas(c,hoje)));
                caixa.addView(partes(botao(t("editar"), () -> editar(c)),
                    botao(t(c.desde.isBefore(hoje)?"encerrar":"excluir"), () ->
                            confirmar(t("encerrarDica"), () -> a.salvar(db -> db.encerrar(c,hoje))))));
            }
            return caixa;
        });
    }

    private String frequencia(Compromisso c) {
        Repeticao r = c.repeticao;
        String texto = r.intervalo == 1 ? t("ciclo." + r.unidade) : t("varios." + r.unidade, r.intervalo);
        if (r.unidade != Repeticao.Unidade.SEMANA) return texto;
        StringJoiner dias = new StringJoiner(" · ");
        for (DayOfWeek dia : DayOfWeek.values()) if ((c.mascara & (1 << (dia.getValue() - 1))) != 0)
            dias.add(dia.getDisplayName(TextStyle.SHORT, BR));
        return texto + " · " + dias;
    }

    private String proximas(Compromisso c, LocalDate hoje) {
        StringJoiner datas = new StringJoiner(" · ");
        LocalDate dia = c.proximaOcorrencia(hoje);
        for (int i = 0; i < 3 && dia != null; i++) {
            datas.add(DATA.format(dia));
            dia = c.proximaOcorrencia(dia.plusDays(1));
        }
        return datas.length() == 0 ? t("semOcorrencias") : t("proximasDatas", datas);
    }

    private void editar(Compromisso c) {
        LocalDate hoje = LocalDate.now();
        boolean separar = c!=null && c.desde.isBefore(hoje);
        Formulario f = new Formulario(t(c==null?"novoFixo":"editarFixo"));
        EditText nome = f.entrada(t("titulo"),c==null?"":c.titulo);
        LongSupplier categoria = f.categoria(c==null?0:c.categoria,0);
        EditText quantidade = f.numeroCampo(t("repetirCada"), c==null?"1":String.valueOf(c.repeticao.intervalo));
        List<String> opcoes = new ArrayList<>();
        for (Repeticao.Unidade u : Repeticao.Unidade.values()) opcoes.add(t("unidade." + u));
        Spinner unidade = f.escolha(t("unidadeFixo"), opcoes,
                (c==null ? Repeticao.Unidade.SEMANA : c.repeticao.unidade).ordinal());
        TextView dica = info(t("diaFixo"));
        f.incluir(dica);
        CheckBox[] dias = new CheckBox[7];
        for (int i=0;i<7;i++)
            dias[i] = f.caixa(DayOfWeek.of(i+1).getDisplayName(TextStyle.FULL,BR),
                    c==null?i<5:(c.mascara & (1<<i))!=0);
        Runnable atualizar = () -> {
            boolean semanal = unidade.getSelectedItemPosition()==Repeticao.Unidade.SEMANA.ordinal();
            dica.setText(t(semanal?"diaFixo":"baseFixo"));
            for (CheckBox dia : dias) dia.setVisibility(semanal?View.VISIBLE:View.GONE);
        };
        atualizar.run();
        unidade.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> pai, View v, int posicao, long id) { atualizar.run(); }
            @Override public void onNothingSelected(AdapterView<?> pai) { }
        });
        EditText de = f.horaCampo(t("inicio"),c==null?"08:00":hora(c.padrao.inicio));
        EditText ate = f.horaCampo(t("fim"),c==null?"09:00":hora((c.padrao.inicio+c.padrao.duracao)%1440));
        CheckBox inteiro = f.caixa(t("inteiro"),c!=null && c.padrao.duracao==1440);
        ate.setEnabled(!inteiro.isChecked());
        inteiro.setOnCheckedChangeListener((v,x) -> ate.setEnabled(!x));
        f.incluir(info(t("passoDica",d.config.passo)));
        CheckBox manter = separar ? f.caixa(t("manterCiclo",DATA.format(c.repeticao.referencia)),true) : null;
        EditText inicio = f.dataCampo(t("desde"),c==null?a.dia:separar?hoje:c.desde);
        if (separar) {
            ViewGroup grupo = (ViewGroup) inicio.getParent();
            Runnable ajustar = () -> {
                if (manter.isChecked()) inicio.setText(DATA.format(hoje));
                for (int i=0; i<grupo.getChildCount(); i++) grupo.getChildAt(i).setEnabled(!manter.isChecked());
            };
            ajustar.run();
            manter.setOnCheckedChangeListener((v,x) -> ajustar.run());
        }
        EditText fim = f.dataCampo(t("ate"),c==null?null:c.ate);
        if (separar) f.incluir(info(t("separar")));
        Map<LocalDate,Compromisso.Horario> mapa = new TreeMap<>();
        if (c!=null) c.excecoes.forEach((dia,h) -> { if (!separar || !dia.isBefore(hoje)) mapa.put(dia,h); });
        LinearLayout lista = coluna();
        f.incluir(lista);
        listar(mapa,lista);
        f.incluir(botao(t("adicionarExcecao"), () -> {
            Formulario exc = new Formulario(t("adicionarExcecao"));
            EditText data = exc.dataCampo(t("data"),a.dia);
            CheckBox cancelar = exc.caixa(t("cancelarNeste"),true);
            EditText h1 = exc.horaCampo(t("inicio"),valor(de)), h2 = exc.horaCampo(t("fim"),valor(ate));
            h1.setEnabled(false);
            h2.setEnabled(false);
            cancelar.setOnCheckedChangeListener((v,x) -> { h1.setEnabled(!x); h2.setEnabled(!x); });
            exc.abrir(t("aplicar"), () -> {
                LocalDate dia = lerData(valor(data));
                Compromisso.Horario horario = null;
                if (!cancelar.isChecked()) {
                    Intervalo h = Intervalo.entre(dia,minuto(valor(h1)),minuto(valor(h2)),false);
                    Agenda.validarPasso(h,d.config.passo);
                    horario = new Compromisso.Horario(h.inicio,h.duracao);
                }
                mapa.put(dia,horario);
                listar(mapa,lista);
            });
        }));
        f.abrir(t("salvar"), () -> {
            int mascara = 0;
            for (int i=0;i<7;i++) if (dias[i].isChecked()) mascara |= 1<<i;
            boolean continuar = separar && manter.isChecked();
            LocalDate data = continuar ? hoje : lerData(valor(inicio));
            if (separar && data.isBefore(hoje)) throw new IllegalArgumentException("DATA_ANTERIOR");
            int m = minuto(valor(de));
            Intervalo h = Intervalo.entre(data,m,inteiro.isChecked()?m:minuto(valor(ate)),inteiro.isChecked());
            if (c==null || c.padrao.inicio!=m || c.padrao.duracao!=h.duracao) Agenda.validarPasso(h,d.config.passo);
            Compromisso novo = new Compromisso(c==null||separar?Banco.NOVO:c.id,categoria.getAsLong(),
                    valor(nome),mascara,new Compromisso.Horario(m,h.duracao),data,
                    valor(fim).isEmpty()?null:lerData(valor(fim)),mapa,
                    Repeticao.configurar(Repeticao.Unidade.values()[unidade.getSelectedItemPosition()],
                            valor(quantidade),data,d.config.primeiroDia,continuar?c.repeticao:null));
            if (novo.proximaPrevista(data)==null) throw new IllegalArgumentException("SEM_OCORRENCIA");
            Runnable salvar = () -> a.salvar(db -> {
                if (separar) db.encerrar(c,hoje);
                db.salvarCompromisso(novo);
            });
            if (c!=null) confirmar(t("revisarSerie"),salvar); else salvar.run();
        });
    }
    private void listar(Map<LocalDate,Compromisso.Horario> mapa,LinearLayout lista) {
        lista.removeAllViews();
        mapa.forEach((dia,h) -> lista.addView(linha(flex(info(DATA.format(dia)+" · "+
                (h==null?t("cancelado"):faixa(new Intervalo(dia,h.inicio,h.duracao))))),
                botao(t("remover"), () -> confirmar(t("limparConfirm"), () -> {mapa.remove(dia); listar(mapa,lista);})))));
    }
}
