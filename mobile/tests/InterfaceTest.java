package br.com.rotina.android;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.widget.FrameLayout;
import java.io.File;
import java.io.FileOutputStream;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,34},manifest=Config.NONE,qualifiers="w360dp-h800dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class InterfaceTest {
    private RotinaActivity activity;
    private View find(View v,String name,boolean button){
        if(v instanceof TextView && (!button||v instanceof Button) && ((TextView)v).getText().toString().equals(name))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View result=find(g.getChildAt(i),name,button);
                if(result!=null)return result;
            }
        }
        return null;
    }
    private View at(String label, boolean button) throws Exception {
        long stop=System.nanoTime()+12_000_000_000L;
        do{
            // A prévia das horas usa um temporizador de 120 ms após cada edição.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
            AlertDialog alert=ShadowAlertDialog.getLatestAlertDialog();
            if(alert!=null && alert.isShowing())fail("Diálogo inesperado em "+label+" · "+shadowOf(alert).getMessage());
            View v=find(activity.getWindow().getDecorView(),label,button);
            if(v!=null)return v;
            Thread.sleep(30);
        }while(System.nanoTime()<stop);
        throw new AssertionError("Controle ausente · "+label);
    }
    private void press(String name)throws Exception{assertTrue(at(name,true).performClick());}
    private void restDay(String label) {
        for(int d=1;d<=31;d++){
            String text=String.format(java.util.Locale.ROOT,"%s %02d",label,d);
            View v=find(activity.getWindow().getDecorView(),text,false);
            if(v instanceof android.widget.CheckBox){
                android.widget.CheckBox day=(android.widget.CheckBox)v;
                assertTrue(day.isChecked());
                day.performClick();
                assertFalse(day.isChecked());
                return;
            }
        }
        fail("Dia ausente · "+label);
    }
    private void checkSize(String name,int width,int height)throws Exception{
        shadowOf(Looper.getMainLooper()).idle();
        FrameLayout container=activity.findViewById(android.R.id.content);
        View root=container.getChildAt(0);
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        checkControls(root);
        String out=System.getProperty("rotina.capturas");
        if(out!=null){
            root.jumpDrawablesToCurrentState();
            Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(image));
            try(FileOutputStream stream=new FileOutputStream(new File(out,name+"-"+width+".png"))){
                assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,stream));
            }finally{image.recycle();}
        }
    }
    private void checkControls(View v){
        if(v.getVisibility()!=View.VISIBLE)return;
        if(v.getParent() instanceof android.widget.LinearLayout){
            View parent=(View)v.getParent();
            assertTrue(v.getClass().getSimpleName()+" · fora da área útil",
                v.getLeft()>=parent.getPaddingLeft() && v.getRight()<=parent.getWidth()-parent.getPaddingRight());
        }
        if(v instanceof Button || v instanceof EditText){
            TextView b=(TextView)v;
            assertTrue(b.getText()+" · largura "+b.getWidth(),b.getWidth()>=48);
            assertTrue(b.getText()+" · altura "+b.getHeight(),b.getHeight()>=48);
        }
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)checkControls(g.getChildAt(i));
        }
    }
    private EditText field(String label)throws Exception{
        View name=at(label,false);
        EditText input=activity.findViewById(name.getLabelFor());
        assertNotNull("Campo sem rótulo · "+label,input);
        return input;
    }
    @Test public void dailyPlan() throws Exception{
        try(org.robolectric.android.controller.ActivityController<RotinaActivity> controller =
                    Robolectric.buildActivity(RotinaActivity.class)){
            activity=controller.get();
            activity.setTheme(android.R.style.Theme_Material_NoActionBar);
            controller.setup();
            at("Criar categoria",true);
            checkSize("inicio",320,640);
            press("Criar categoria");
            field("Nome").setText("Estudo");
            press("Salvar");
            at("Novo bloco",true);
            press("Novo bloco");
            field("Nome").setText("Leitura da manhã");
            android.widget.Spinner category=activity.findViewById(at("Categoria",false).getLabelFor());
            assertEquals(1,category.getCount());
            assertEquals("Estudo",category.getSelectedItem().toString());
            press("Salvar");
            at("Leitura da manhã",false);
            at("•••",true);
            checkSize("agenda",360,800);
            checkSize("agenda",800,470);
            press("Semana");
            at("Hoje",true);
            checkSize("semana",320,720);
            press("Hoje");
            at("23h",false);
            press("Horas");
            at("Organogramas",false);
            field("Estudo").setText("1:30");
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(190));
            at("0 min para agendar · 1h30 de referência",false);
            android.widget.CheckBox include=(android.widget.CheckBox)at("Agendar · Estudo",false);
            assertFalse(include.isChecked());
            include.performClick();
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(190));
            at("1h30 para agendar · 0 min de referência",false);
            checkSize("horas",320,700);
            if(System.getProperty("rotina.capturas")!=null){
                TextView title=(TextView)find(activity.getWindow().getDecorView(),"Organogramas",false);
                assertEquals("O título deve caber em uma linha",1,title.getLineCount());
            }
            checkSize("horas",360,800);
            press("Salvar cotas");
            at("Excluir organograma",true);
            press("Checklist");
            at("Tarefas avulsas",false);
            press("+  Tarefa avulsa");
            field("Nome").setText("Revisar notas");
            press("Salvar");
            at("Concluir",true);
            press("Concluir");
            at("Reabrir",true);
            press("+  Tarefa avulsa");
            field("Nome").setText("Caminhada");
            android.widget.Spinner recurrence=activity.findViewById(at("Repetição",false).getLabelFor());
            assertEquals(View.GONE,field("Vezes por dia").getVisibility());
            recurrence.setSelection(3);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(View.VISIBLE,field("Vezes por dia").getVisibility());
            field("Vezes por dia").setText("2");
            press("3");
            at("6x na semana ativa · 2x em cada dia marcado",false);
            assertTrue(((android.widget.CheckBox)at("Seg",false)).isChecked());
            assertTrue(((android.widget.CheckBox)at("Qua",false)).isChecked());
            assertTrue(((android.widget.CheckBox)at("Sex",false)).isChecked());
            checkSize("frequencia",360,1530);
            press("7");
            at("14x na semana ativa · 2x em cada dia marcado",false);
            press("Salvar");
            at("+1 execução",true);
            press("+1 execução");
            at("Desfazer 1",true);
            at("Execuções · 2 de 3",false);
            checkSize("tarefas",360,800);
            press("Imprimir");
            at("Salvar PDF",true);
            checkSize("impressao",360,800);
            press("Fixos");
            press("Novo compromisso");
            at("Repetir a cada",false);
            field("Vezes por dia").setText("2");
            field("Outros inícios · hh:mm, hh:mm").setText("16:00");
            press("4");
            at("8x na semana ativa · 2x em cada dia marcado",false);
            checkSize("fixo",320,640);
            checkSize("fixo",600,820);
            checkSize("fixo",840,960);
            android.widget.Spinner unit=activity.findViewById(at("Unidade",false).getLabelFor());
            View weekdays=at("Dias da semana",false);
            unit.setSelection(2);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(View.GONE,weekdays.getVisibility());
            unit.setSelection(1);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(View.VISIBLE,weekdays.getVisibility());
            field("Nome").setText("Ensaio de cancelamento");
            press("Cancelar");
            AlertDialog discard=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(discard!=null && discard.isShowing());
            assertTrue(discard.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
            at("Novo compromisso",true);
            press("Novo compromisso");
            field("Nome").setText("Exercício");
            field("Vezes por dia").setText("2");
            field("Início").setText("10:00");
            field("Fim").setText("10:30");
            field("Outros inícios · hh:mm, hh:mm").setText("16:00");
            press("7");
            press("Salvar");
            long limit=System.nanoTime()+12_000_000_000L;
            AlertDialog confirm;
            do {
                shadowOf(Looper.getMainLooper()).idle();
                confirm=ShadowAlertDialog.getLatestAlertDialog();
                if(confirm!=null && confirm.isShowing())break;
                Thread.sleep(30);
            }while(System.nanoTime()<limit);
            assertTrue(confirm!=null && confirm.isShowing());
            assertTrue(shadowOf(confirm).getMessage().toString().contains("14x por semana"));
            assertTrue(confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
            at("Novo compromisso",true);
            at("Exercício",false);
            checkSize("horarios",360,760);
            press("Agenda");
            at("10:00 – 10:30",false);
            at("16:00 – 16:30",false);
            checkSize("repeticoes",360,1230);
            press("Fixos");
            press("Novo compromisso");
            field("Nome").setText("Organizar materiais");
            field("Vezes por dia").setText("2");
            press("7");
            View start=at("Início",false),end=at("Fim",false),slots=at("Outros inícios · hh:mm, hh:mm",false);
            android.widget.CheckBox flexible=(android.widget.CheckBox)at("Sem horário",false);
            flexible.performClick();
            assertEquals(View.GONE,start.getVisibility());
            assertEquals(View.GONE,end.getVisibility());
            assertEquals(View.GONE,slots.getVisibility());
            checkSize("sem-horario",360,840);
            flexible.performClick();
            assertEquals(View.VISIBLE,start.getVisibility());
            assertEquals(View.VISIBLE,slots.getVisibility());
            flexible.performClick();
            press("Salvar");
            at("Organizar materiais",false);
            press("Agenda");
            at("Compromissos sem horário",false);
            press("+1 execução");
            at("Desfazer 1",true);
            checkSize("ao-longo-do-dia",360,1480);
            press("Lista");
            at("Tarefas avulsas",false);
            at("Estudo\n1 de 2 · Resta 1",false);
            press("Desfazer 1");
            at("Estudo\n0 de 2 · Restam 2",false);
            press("Horas");
            at("Agendar · Estudo",false);
            press("Gerar");
            press("Só fixos e tarefas");
            at("Ao longo do dia",false);
            checkSize("so-fixos",360,980);
            press("Descartar simulação");
            at("Incluir metas marcadas",true);
            press("Horas");
            at("Agendar · Estudo",false);
            press("Semana");
            at("Distribuir as horas nos dias marcados",false);
            restDay("Sáb");
            restDay("Dom");
            field("Estudo").setText("60:00");
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(190));
            at("0 min para agendar · 60h de referência",false);
            at("60h · Média de 12h por dia · Feito 0 min · Saldo 60h",false);
            checkSize("metas-semana",320,920);
            press("Horas");
            AlertDialog abandon=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(abandon!=null && abandon.isShowing());
            assertTrue(abandon.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
            at("0 min para agendar · 0 min de referência",false);
            press("Mais");
            at("Impressão e PDF",true);
            checkSize("mais",360,750);
        }
    }
}
