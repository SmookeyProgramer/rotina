package br.com.rotina.android.telas;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import br.com.rotina.android.R;
import java.util.List;

/** Faixas proporcionais à capacidade civil. Os valores também aparecem em texto. */
final class Grafico extends View {
    private final Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Integer> valores, cores;
    private final int limite;

    Grafico(Context contexto, List<Integer> valores, List<Integer> cores, int limite) {
        super(contexto);
        this.valores = valores;
        this.cores = cores;
        this.limite = limite;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onMeasure(int largura, int altura) {
        setMeasuredDimension(MeasureSpec.getSize(largura), Math.round(getResources().getDisplayMetrics().density*22));
    }
    @Override protected void onDraw(Canvas canvas) {
        float y = getHeight()/4f;
        tinta.setColor(getContext().getColor(R.color.borda));
        canvas.drawRoundRect(0,y,getWidth(),3*y,y,y,tinta);
        float x = 0;
        for (int i=0; i<valores.size(); i++) {
            tinta.setColor(cores.get(i));
            float fim = x + (float) getWidth() * valores.get(i) / limite;
            canvas.drawRect(x,y,fim,3*y,tinta);
            x = fim;
        }
    }
}
