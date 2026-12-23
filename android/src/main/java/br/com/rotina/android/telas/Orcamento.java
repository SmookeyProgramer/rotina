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

import br.com.rotina.core.geracao.Gerador;

final class Orcamento extends Ui {
    private final Dados d;
    private final Map<Long,Integer> cotas = new TreeMap<>();
    private final TextView livre;
    private Button salvar;
    private int fixos;

    Orcamento(MainActivity app) {
        super(app);
        d = app.d;
        livre = titulo("");
    }

    void mostrar() {
        if (a.tela==GERAR) { gerar(); return; }
        if (d.plano!=null) cotas.putAll(d.plano.cotas);
        salvar = principal(t("salvarPlano"), this::salvar);
        a.raiz.acoes.addView(salvar);
        a.raiz.faixa.addView(livre);
        atualizar();
    }

    private void atualizar() {
        a.itens.clear();
        int limite = d.periodo.minutos();
        long total = 0;
        List<Integer> valores = new ArrayList<>(), cores = new ArrayList<>();
        for (Map.Entry<Long,Integer> item : cotas.entrySet()) {
            total += item.getValue();
            valores.add(item.getValue());
            cores.add(Color.parseColor(d.categorias.get(item.getKey()).cor));
        }
        salvar.setEnabled(total<=limite);
        salvar.setAlpha(total<=limite?1f:0.45f);
        livre.setText(total>limite?t("excesso",tempo(total-limite)):t("livreCotas",tempo(limite-total)));
        livre.setTextColor(cor(total>limite?R.color.alerta:R.color.realce));
        adicionar(cartao(titulo(t("capacidade",tempo(limite))),new Grafico(a,valores,cores,limite),info(t("minutoDica"))));
        for (Categoria c : d.categorias.values()) {
            if (c.arquivada && !d.comparacao.containsKey(c.id) && !cotas.containsKey(c.id)) continue;
            int min = cotas.getOrDefault(c.id,0);
            long usado = d.comparacao.containsKey(c.id)?d.comparacao.get(c.id).realizado:0;
            adicionar(() -> {
                LinearLayout linha = cartao(linha(ponto(c),flex(titulo(c.nome+(c.arquivada?" · "+t("arquivada"):""))),
                                texto(tempo(min),16,true,cor(R.color.realce))),
                        info(t("valorCota", tempo(min),percentual((min*1000L+limite/2)/limite))),
                        info(t("usoCota",tempo(usado),tempo(min-usado))));
                clique(linha, () -> editar(c,min));
                return linha;
            });
        }
        adicionar(botao(t("copiarDe"), () -> escolherData(d.periodo.inicio.minusDays(1), this::copiar)));
        if (d.plano!=null) adicionar(botao(t("excluir"), () -> confirmar(t("excluirPlano"),
                () -> a.salvar(db -> db.excluirPlano(d.periodo),db -> db.salvarOrganograma(d.plano)))));
        adicionar(botao(t("CHECKLIST"), () -> a.ir(CHECKLIST)));
        adicionar(botao(t("GERAR"), () -> a.ir(GERAR)));
    }
    private void editar(Categoria c, int min) {
        Formulario f = new Formulario(c.nome);
        EditText campo = f.numeroCampo(t("cota"),Integer.toString(min));
        campo.setSelectAllOnFocus(true);
        TextView saldo = info(livre.getText().toString());
        long disponivel = (long)d.periodo.minutos()+min-cotas.values().stream().mapToLong(Integer::longValue).sum();
        observar(campo, () -> {
            try {
                long livre = disponivel - (valor(campo).isEmpty()?0:numero(valor(campo)));
                saldo.setText(livre<0?t("excesso",tempo(-livre)):t("livreCotas",tempo(livre)));
                saldo.setTextColor(cor(livre<0?R.color.alerta:R.color.realce));
            } catch (IllegalArgumentException e) { saldo.setText(t("NUMERO_INVALIDO")); }
        });
        f.incluir(saldo);
        f.abrir(t("aplicar"), () -> {
            int valor = numero(valor(campo));
            if (valor==0) cotas.remove(c.id); else cotas.put(c.id,valor);
            a.alterado = true;
            atualizar();
            a.publicar(true);
        });
    }

    private void copiar(LocalDate dia) {
        Periodo origem = Periodo.contendo(d.periodo.tipo,dia,d.config.primeiroDia);
        Runnable buscar = () -> a.executar(db -> db.plano(origem), plano -> {
            if (plano==null) throw new IllegalArgumentException("SEM_FONTE");
            cotas.clear();
            cotas.putAll(plano.cotas);
            a.alterado=true;
            atualizar();
            a.publicar(false);
            a.aviso(t("copiado"));
        });
        if (a.alterado) confirmar(t("descartar"),buscar); else buscar.run();
    }
    private void salvar() {
        Organograma novo = new Organograma(d.periodo,cotas);
        Runnable gravar = () -> a.salvar(db -> db.salvarOrganograma(novo),
                d.plano==null ? db -> db.excluirPlano(d.periodo) : db -> db.salvarOrganograma(d.plano));
        if (d.plano!=null) confirmar(t("trocarCota"),gravar); else gravar.run();
    }

    private void gerar() {
        RadioGroup modos = new RadioGroup(a);
        RadioButton manter = new RadioButton(a), zero = new RadioButton(a);
        manter.setId(View.generateViewId());
        zero.setId(View.generateViewId());
        manter.setText(t("regenerar"));
        zero.setText(t("zero"));
        manter.setMinHeight(dp(48));
        zero.setMinHeight(dp(48));
        modos.addView(manter);
        modos.addView(zero);
        modos.check(manter.getId());
        adicionar(cartao(modos,info(t("modoDica")),principal(t("simular"), () -> {
            Gerador.Modo modo = zero.isChecked()?Gerador.Modo.DO_ZERO:Gerador.Modo.REGENERAR;
            a.executar(db -> new Planejamento(db).simular(d.periodo,modo), this::relatorio);
        })));
        fixos = a.itens.size();
        modos.setOnCheckedChangeListener((v,i) -> { limpar(); a.publicar(false); });
    }
    private void limpar() {
        a.itens.subList(fixos,a.itens.size()).clear();
        a.raiz.acoes.removeAllViews();
    }
    private void relatorio(Planejamento.Proposta proposta) {
        limpar();
        Gerador.Resultado r = proposta.resultado;
        adicionar(titulo(t("relatorio")));
        if (r.orcamento!=null) {
            StringJoiner fontes = new StringJoiner(" + ");
            for (Periodo p : r.orcamento.fontes) fontes.add(t(p.tipo.name())+" "+periodo(p));
            adicionar(info(t(r.orcamento.convertida()?"conversao":"origem",fontes)));
            if (r.orcamento.convertida()) adicionar(info(t("arredondado",d.config.passo)));
            for (long id : r.orcamento.divergentes) adicionar(alerta(t("divergencia",d.categorias.get(id).nome)));
        }
        for (Gerador.Aviso aviso : r.avisos) adicionar(() -> {
            String texto = t("motivo."+aviso.motivo);
            if (aviso.categoria!=0) texto = d.categorias.get(aviso.categoria).nome+" · "+texto;
            if (aviso.minutos>0) texto += " · "+tempo(aviso.minutos);
            if (aviso.primeiro!=null) texto += " · "+d.nome(aviso.primeiro)+" "
                    +DATA.format(aviso.primeiro.horario.dia)+" "+faixa(aviso.primeiro.horario);
            if (aviso.segundo!=null) texto += " × "+d.nome(aviso.segundo)+" "+faixa(aviso.segundo.horario);
            return alerta(texto);
        });
        if (!r.aplicavel) {
            Tela alvo = r.orcamento==null?ORGANOGRAMAS:FIXOS;
            adicionar(botao(t(alvo.name()), () -> a.ir(alvo)));
        } else {
            adicionar(info(t("saldoAgenda",tempo(r.semBlocos),tempo(r.disponivelNaGrade))));
            Comparacao.porCategoria(d.periodo,r.blocos,r.orcamento.plano).forEach((id,v) -> adicionar(() ->
                    cartao(titulo(d.categorias.get(id).nome),info(t("relatoCota",tempo(v.cota),tempo(v.planejado),
                            tempo(r.faltas.getOrDefault(id,0)))))));
            adicionar(info(t("mudancas",r.blocos.size(),r.remover.size(),
                    r.entrada.modo==Gerador.Modo.DO_ZERO?r.entrada.reservas.size():0)));
            for (Bloco b : r.blocos) adicionar(() -> cartao(linha(ponto(d.categorias.get(b.categoria)),flex(titulo(d.nome(b)))),
                    info(DATA.format(b.horario.dia)+"   "+faixa(b.horario))));
            a.raiz.acoes.addView(principal(t("aplicarProposta"), () -> {
                Runnable aplicar = () -> a.executar(db -> { proposta.aplicar(true); return true; }, ok -> {
                    a.aviso(t("gerado"));
                    a.ir(MainActivity.destino(d.periodo.tipo),a.dia,d.periodo.tipo);
                });
                if (proposta.requerConfirmacao()) confirmar(t("confirmarGeracao",r.remover.size()),aplicar);
                else aplicar.run();
            }));
        }
        a.publicar(false);
        a.raiz.lista.scrollToPosition(fixos);
    }
}
