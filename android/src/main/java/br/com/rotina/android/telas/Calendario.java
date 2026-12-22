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

import android.graphics.*;
import android.text.InputType;
import java.time.format.DateTimeFormatter;
import java.util.function.LongSupplier;

final class Calendario extends Ui {
    private final Dados d;
    Calendario(MainActivity app) { super(app); d = app.d; }

    void mostrar() {
        a.raiz.atalhos.addView(icone(R.drawable.ic_novo, t("novo"), () -> editar(null, false)));
        Comparacao total = Comparacao.total(d.comparacao.values());
        int n = (int) d.blocos.stream().filter(Bloco::concluido).count();
        long pct = total.planejado == 0 ? 0 : (100 * total.realizado + total.planejado / 2) / total.planejado;
        LinearLayout resumo = cartao(linha(flex(titulo(t("progresso"))), texto(pct+"%", 21, true, cor(R.color.realce))),
                new Grafico(a, Collections.singletonList((int)Math.min(pct,100)),
                        Collections.singletonList(cor(R.color.acao)),100),
                info(t("comparacao", tempo(total.planejado), tempo(total.realizado))),
                info(t("diferenca")+"   "+delta(total)), info(t("concluidos",n,d.blocos.size())));
        if (d.plano != null) resumo.addView(info(t("livreCotas",tempo(d.plano.livre))));
        resumo.addView(botao(t("comparar"),this::comparar));
        adicionar(resumo);
        if (a.tela == HOJE) {
            if (d.blocos.isEmpty()) adicionar(cartao(titulo(t("vazioAgenda")), info(t("vazioDica")),
                    botao(t("definirCotas"), () -> a.ir(ORGANOGRAMAS))));
            else adicionar(titulo(t("programacao")));
            dia(a.dia);
            LinearLayout nota = cartao(titulo(t("anotacoes")), info(d.anotacao.isEmpty() ? t("anotacaoVazia") : d.anotacao));
            clique(nota, this::anotar);
            adicionar(nota);
        } else {
            for (int i=0; i<d.periodo.dias; i++) {
                LocalDate data = d.periodo.inicio.plusDays(i);
                Periodo p = new Periodo(Periodo.Tipo.DIA, data);
                int min = d.blocos.stream().mapToInt(b -> b.horario.minutos(p)).sum();
                adicionar(() -> {
                    LinearLayout caixa = cartao(linha(flex(titulo(data(data,"EEE, dd MMM"))),
                            texto(tempo(min),16,true,cor(R.color.realce))),
                            info(t("minutosLivres",tempo(1440-min))));
                    clique(caixa, () -> a.ir(HOJE, data, Periodo.Tipo.DIA));
                    return caixa;
                });
                if (a.tela == SEMANA) dia(data);
            }
        }
    }

    private void dia(LocalDate dia) {
        Periodo p = new Periodo(Periodo.Tipo.DIA, dia);
        for (Bloco bloco : d.blocos) {
            int min = bloco.horario.minutos(p);
            if (min > 0) adicionar(() -> atividade(bloco, dia, min));
        }
        for (Intervalo h : d.entrada.reservas) if (h.dia.equals(dia))
            adicionar(() -> cartao(info(t("faixaLivre", faixa(h))), botao(t("liberar"), () ->
                    confirmar(t("perguntaLiberar"), () -> a.salvar(db ->
                            db.substituirFaixas(dia,Edicao.faixas(d.entrada.reservas,h)))))));
    }

    private View atividade(Bloco b, LocalDate dia, int min) {
        boolean fixo = b.origem == Bloco.Origem.FIXO;
        Categoria c = d.categorias.get(b.categoria);
        String estado = fixo ? t("fixo") : b.travado ? t("travado") : b.editado ? t("editado") : "";
        int inicio = b.horario.dia.equals(dia) ? b.horario.inicio : 0;
        String horas = hora(inicio)+" – "+hora(inicio+min);
        LinearLayout corpo = coluna(texto(horas,14,true,cor(R.color.realce)),titulo(d.nome(b)),
                info(c.nome+" · "+tempo(min)+(estado.isEmpty()?"":" · "+estado)));
        if (b.concluido()) corpo.addView(info(t("feitoEm",tempo(real(b)))));
        if (!b.descricao.isEmpty()) corpo.addView(info(b.descricao));
        CheckBox feito = new CheckBox(a);
        feito.setChecked(b.concluido());
        feito.setContentDescription(t(b.concluido()?"reabrir":"concluir")+" · "+d.nome(b));
        clique(feito, () -> { feito.setChecked(b.concluido()); alternar(b); });
        LinearLayout linha = cartao(linha(ponto(c), flex(corpo), feito));
        clique(corpo, () -> { if (fixo) a.ir(FIXOS); else editar(b,false); });
        corpo.setOnLongClickListener(v -> { opcoes(b); return true; });
        Button opcoes = botao("•••", () -> opcoes(b));
        opcoes.setContentDescription(t("maisAcoes")+" · "+d.nome(b));
        linha.addView(linha(flex(botao(t("registrar"), () -> realizado(b))),opcoes));
        return linha;
    }

    private void opcoes(Bloco b) {
        LinkedHashMap<String,Runnable> itens = new LinkedHashMap<>();
        if (b.origem != Bloco.Origem.FIXO) {
            itens.put(t("editarBloco"), () -> editar(b,false));
            itens.put(t(b.travado?"destravar":"travar"), () ->
                    a.salvar(db -> db.salvarBloco(b.travar(!b.travado)),db -> db.salvarBloco(b)));
            if (!b.concluido()) {
                itens.put(t("dividir"), () -> dividir(b));
                itens.put(t("remover"), () -> confirmar(t("reservar"), () ->
                        a.salvar(db -> db.remover(b), db -> db.editar(new Bloco(-1,b.categoria,b.horario,
                                b.titulo,b.descricao,b.origem,null,b.editado,b.travado,null)))));
            }
        } else itens.put(t("FIXOS"), () -> a.ir(FIXOS));
        itens.put(t("duplicar"), () -> editar(b,true));
        itens.put(t("registrar"), () -> realizado(b));
        itens.put(t(b.concluido()?"reabrir":"concluir"), () -> alternar(b));
        menu(d.nome(b),itens);
    }

    private void editar(Bloco b, boolean copiar) {
        Formulario f = new Formulario(t(copiar?"duplicar":b==null?"novo":"editarBloco"));
        EditText titulo = f.entrada(t("titulo"),b==null?"":b.titulo);
        titulo.setHint(t("tituloOpcional"));
        LongSupplier cat = f.categoria(b==null?0:b.categoria,0);
        LocalDate data = b==null ? a.dia : copiar ? b.horario.fim().toLocalDate() : b.horario.dia;
        EditText dataCampo = f.dataCampo(t("data"),data);
        int inicio = b==null?540:copiar?(b.horario.inicio+b.horario.duracao)%1440:b.horario.inicio;
        int duracao = b==null?60:b.horario.duracao;
        EditText de = f.horaCampo(t("inicio"),hora(inicio));
        EditText ate = f.horaCampo(t("fim"),hora((inicio+duracao)%1440));
        CheckBox inteiro = f.caixa(t("inteiro"),duracao==1440);
        ate.setEnabled(!inteiro.isChecked());
        inteiro.setOnCheckedChangeListener((v,ativo) -> ate.setEnabled(!ativo));
        f.incluir(info(t("passoDica",d.config.passo)));
        EditText descricao = f.entrada(t("descricao"),b==null?"":b.descricao);
        descricao.setSingleLine(false);
        CheckBox trava = f.caixa(t("fixar"),b!=null && !copiar && b.travado);
        f.abrir(t("salvar"), () -> {
            int m = minuto(valor(de));
            Intervalo h = Intervalo.entre(lerData(valor(dataCampo)),m,
                    inteiro.isChecked()?m:minuto(valor(ate)),inteiro.isChecked());
            boolean novo = b==null || copiar;
            if (novo || !h.equals(b.horario)) Agenda.validarPasso(h,d.config.passo);
            Bloco item = new Bloco(novo?-1:b.id,cat.getAsLong(),h,valor(titulo),valor(descricao),
                    novo?Bloco.Origem.MANUAL:b.origem,null,true,trava.isChecked(),novo?null:b.realizado);
            Runnable salvar = () -> a.salvar(db -> db.editar(item), novo?null:db -> db.editar(b));
            if (!novo && b.concluido()) confirmar(t("alterarConcluido"),salvar);
            else salvar.run();
        });
    }

    private void dividir(Bloco b) {
        int passo = d.config.passo;
        if (b.horario.duracao < 2*passo) throw new IllegalArgumentException("CORTE_INVALIDO");
        Formulario f = new Formulario(t("dividir"));
        EditText p = f.numeroCampo(t("primeira"),Integer.toString(b.horario.duracao/(2*passo)*passo));
        f.abrir(t("confirmar"), () -> {
            int corte = numero(valor(p));
            if (corte%passo!=0) throw new IllegalArgumentException("PASSO_INVALIDO");
            List<Bloco> resultado = Edicao.dividir(b,corte,-1);
            a.salvar(db -> resultado.forEach(db::editar));
        });
    }

    private int real(Bloco b) { return b.realizado.parcelas.stream().mapToInt(p -> p.minutos).sum(); }

    private void alternar(Bloco b) {
        if (b.concluido()) confirmar(t("confirmarReabrir"), () -> a.salvar(db -> db.salvarBloco(
                new Bloco(b.id,b.categoria,b.horario,b.titulo,b.descricao,b.origem,b.compromisso,b.editado,b.travado,null)),
                db -> db.salvarBloco(b)));
        else concluir(b,Realizado.informar(b.horario,b.horario.duracao));
    }
    private void concluir(Bloco b, Realizado realizado) {
        Runnable salvar = () -> a.salvar(db -> db.salvarBloco(b.concluir(realizado)),b.id>0?db -> db.salvarBloco(b):null);
        if (b.concluido()) confirmar(t("substituirReal"),salvar); else salvar.run();
    }
    private void realizado(Bloco b) {
        Formulario f = new Formulario(t("registrar"));
        EditText minutos = f.numeroCampo(t("minutosFeitos"), Integer.toString(b.concluido()?real(b):b.horario.duracao));
        List<Realizado.Parcela> ps = b.concluido()?b.realizado.parcelas:Collections.emptyList();
        boolean horas = !ps.isEmpty() && ps.get(0).inicio!=null;
        CheckBox usar = f.caixa(t("usarHoras"),horas);
        LocalDateTime inicio = horas?ps.get(0).inicio.toLocalDateTime():b.horario.dia.atStartOfDay().plusMinutes(b.horario.inicio);
        LocalDateTime fim = horas?ps.get(ps.size()-1).fim.toLocalDateTime():b.horario.fim();
        String zona = horas?ps.get(0).fuso.getId():ZoneId.systemDefault().getId();
        int pos = f.campos.getChildCount();
        f.incluir(info(t("realFuso")));
        Instante de = new Instante(f, inicio, zona, true);
        Instante ate = new Instante(f, fim, zona, false);
        Runnable atualizar = () -> {
            for(int i=pos; i<f.campos.getChildCount(); i++)
                f.campos.getChildAt(i).setVisibility(usar.isChecked()?View.VISIBLE:View.GONE);
            minutos.setEnabled(!usar.isChecked());
        };
        usar.setOnCheckedChangeListener((v,ativo) -> atualizar.run());
        atualizar.run();
        f.abrir(t("salvar"), () -> concluir(b,usar.isChecked()?Realizado.entre(de.obter(),ate.obter(),null):
                Realizado.informar(b.horario,numero(valor(minutos)))));
    }

    private final class Instante {
        final EditText data, horario, fuso;
        final Spinner escolha;
        Instante(Formulario f, LocalDateTime instante, String zona, boolean inicio) {
            data = f.dataCampo(t(inicio?"inicio":"fim"),instante.toLocalDate());
            horario = f.horaCampo(t("hora"),instante.format(DateTimeFormatter.ofPattern("HH:mm",BR)));
            fuso = f.entrada(t("fuso"),zona);
            escolha = f.escolha(t(inicio?"repetidoInicio":"repetidoFim"),
                    Arrays.asList(t("automatico"),t("primeiro"),t("segundo")),0);
        }
        ZonedDateTime obter() {
            LocalDateTime local = lerData(valor(data)).atStartOfDay().plusMinutes(minuto(valor(horario)));
            ZoneId zona = ZoneId.of(valor(fuso));
            List<ZoneOffset> offsets = zona.getRules().getValidOffsets(local);
            int i = escolha.getSelectedItemPosition();
            return Realizado.resolver(local,zona,offsets.size()==2 && i>0 ? offsets.get(i-1) : null);
        }
    }

    private String delta(Comparacao c) {
        Long pct = c.percentualEmDecimos();
        return tempo(c.diferenca())+" · "+(pct==null?t("semBase"):percentual(pct));
    }
    private void comparar() {
        LinearLayout lista = coluna(info(t("legendaComparacao")));
        lista.setPadding(dp(20),dp(12),dp(20),dp(12));
        for (Categoria c : d.categorias.values()) {
            Comparacao v = d.comparacao.get(c.id);
            if (v!=null) lista.addView(cartao(linha(ponto(c),titulo(c.nome)),
                    info(t("comparacao",tempo(v.planejado),tempo(v.realizado))),info(delta(v))));
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(lista);
        new AlertDialog.Builder(a).setTitle(t("comparar")).setView(scroll).setPositiveButton(t("fechar"),null).show();
    }

    private void anotar() {
        Formulario f = new Formulario(t("editarNota"));
        EditText nota = f.entrada(t("anotacoes"),d.anotacao);
        nota.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        nota.setMinLines(4);
        LocalDate dia = a.dia;
        f.abrir(t("salvar"), () -> {
            String s = valor(nota);
            Runnable salvar = () -> a.salvar(db -> db.salvarAnotacao(dia,s), db -> db.salvarAnotacao(dia,d.anotacao));
            if (s.isEmpty() && !d.anotacao.isEmpty()) confirmar(t("apagarNota"), salvar); else salvar.run();
        });
    }
}
