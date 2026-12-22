package br.com.rotina.android.telas;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import br.com.rotina.android.R;
import br.com.rotina.core.impressao.Pagina;

/** A prévia usa as mesmas coordenadas e quebras de linha do PDF. */
final class Folha extends View {
    private final Pagina pagina;
    private final Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG);

    Folha(Context contexto,Pagina pagina) {
        super(contexto);
        this.pagina = pagina;
        tinta.setTypeface(getResources().getFont(R.font.liberation_mono));
        tinta.setColor(Color.BLACK);
        tinta.setSubpixelText(true);
    }

    @Override protected void onMeasure(int largura, int altura) {
        int w = MeasureSpec.getSize(largura);
        setMeasuredDimension(w,(int)((long) w * Pagina.ALTURA / Pagina.LARGURA));
    }
    @Override protected void onDraw(Canvas c) {
        c.drawColor(Color.WHITE);
        float esc = getWidth()/(float)Pagina.LARGURA;
        tinta.setStrokeWidth(Math.max(1f,esc*25400/144));
        for (Pagina.Elemento e : pagina.elementos) {
            float x = esc*e.x, y = esc*e.y;
            if (e.tipo==Pagina.Tipo.TEXTO) {
                tinta.setStyle(Paint.Style.FILL);
                tinta.setTextSize(e.decimosPt*esc*25400/720);
                c.drawText(e.texto,x,y,tinta);
            } else {
                tinta.setStyle(Paint.Style.STROKE);
                float fim = x+esc*e.largura, base = y+esc*e.altura;
                if (e.tipo==Pagina.Tipo.CAIXA) c.drawRect(x,y,fim,base,tinta);
                else c.drawLine(x,y,fim,base,tinta);
            }
        }
    }
}
