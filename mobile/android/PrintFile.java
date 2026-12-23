package br.com.rotina.android;

import android.graphics.*;
import android.graphics.pdf.*;
import android.os.*;
import android.print.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.JSONArray;

/** O PDF final é produzido no Rust. O serviço do Android pode pedir só algumas folhas. */
final class PrintFile extends PrintDocumentAdapter {
    private final File file;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private int count;
    PrintFile(File file) { this.file=file; }
    static void render(File file, JSONArray pages) throws Exception {
        PdfDocument document=new PdfDocument();
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setStrokeWidth(0.7f);
        try (OutputStream out=new FileOutputStream(file)) {
            for (int i=0;i<pages.length();i++) {
                PdfDocument.Page page=document.startPage(new PdfDocument.PageInfo.Builder(595,842,i+1).create());
                try {
                    Canvas canvas=page.getCanvas();
                    JSONArray commands=pages.getJSONArray(i);
                    for(int k=0;k<commands.length();k++){
                        JSONArray op=commands.getJSONArray(k);
                        float x=(float)op.getDouble(1), y=(float)op.getDouble(2), n=(float)op.getDouble(3);
                        if ("text".equals(op.getString(0))) {
                            paint.setTextSize(n);
                            paint.setTextScaleX(1);
                            String s=op.getString(4);
                            float length=paint.measureText(s);
                            if (length>552-x) paint.setTextScaleX((552-x)/length);
                            canvas.drawText(s,x,y,paint);
                        } else canvas.drawLine(x,y,n,(float)op.getDouble(4),paint);
                    }
                } finally { document.finishPage(page); }
            }
            document.writeTo(out);
        } finally { document.close(); }
    }
    private PdfRenderer open() throws IOException {
        return new PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY));
    }
    @Override public void onLayout(PrintAttributes old,PrintAttributes current,CancellationSignal cancel,
                                   LayoutResultCallback callback, Bundle extras) {
        io.execute(() -> {
            if(cancel.isCanceled()){callback.onLayoutCancelled();return;}
            try(PdfRenderer pdf=open()) {
                count=pdf.getPageCount();
                callback.onLayoutFinished(new PrintDocumentInfo.Builder(file.getName())
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(count).build(),false);
            } catch(Exception e) { callback.onLayoutFailed("Não foi possível abrir o PDF."); }
        });
    }
    @Override public void onWrite(PageRange[] ranges,ParcelFileDescriptor dest,CancellationSignal cancel,WriteResultCallback callback) {
        io.execute(() -> {
            try(OutputStream out=new ParcelFileDescriptor.AutoCloseOutputStream(dest)) {
                if (ranges.length==1 && ranges[0].getStart()==0 && ranges[0].getEnd()>=count-1) {
                    try(InputStream in=new FileInputStream(file)) {
                        byte[] buf=new byte[32768];
                        for (int n;(n=in.read(buf))!=-1 && !cancel.isCanceled();) out.write(buf,0,n);
                    }
                } else {
                    PdfDocument selected=new PdfDocument();
                    try(PdfRenderer src=open()) {
                        for(int i=0;i<count && !cancel.isCanceled();i++) {
                            boolean include=false;
                            for (PageRange r:ranges) include |= i>=r.getStart() && i<=r.getEnd();
                            if(!include) continue;
                            try(PdfRenderer.Page page=src.openPage(i)) {
                                int w=page.getWidth(), h=page.getHeight();
                                Bitmap bitmap=Bitmap.createBitmap(w*2,h*2,Bitmap.Config.ARGB_8888);
                                bitmap.eraseColor(Color.WHITE);
                                page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                                PdfDocument.Page p=selected.startPage(new PdfDocument.PageInfo.Builder(w,h,i+1).create());
                                p.getCanvas().drawBitmap(bitmap,null,new Rect(0,0,w,h),null);
                                selected.finishPage(p);
                                bitmap.recycle();
                            }
                        }
                        if (!cancel.isCanceled()) selected.writeTo(out);
                    } finally { selected.close(); }
                }
                out.flush();
            } catch(Exception e) {callback.onWriteFailed("Falha ao enviar o PDF para impressão.");return;}
            if(cancel.isCanceled()) callback.onWriteCancelled(); else callback.onWriteFinished(ranges);
        });
    }
    @Override public void onFinish() { io.shutdown(); }
}
