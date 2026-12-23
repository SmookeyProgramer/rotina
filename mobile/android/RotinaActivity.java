package br.com.rotina.android;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.print.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

/** Fronteira de plataforma. A sessão, as telas e todas as operações da agenda ficam no Rust. */
public final class RotinaActivity extends Activity {
    static { System.loadLibrary("rotina"); }
    private static native String dispatch(String db, String cache, String command, String fields);
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final int OPEN = 31, SAVE = 32;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean busy;
    private String pendingFile;
    private Views views;
    private String db;
    private File cache;
    private int generation;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        db = getDatabasePath("rotina.db").getPath();
        cache = new File(getCacheDir(), "documentos");
        if (state != null) pendingFile = state.getString("file");
        setContentView(new ProgressBar(this));
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> press("back"));
        }
        run("view", "{}");
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("file", pendingFile);
        super.onSaveInstanceState(state);
    }
    @Override public void onBackPressed() { press("back"); }

    void press(String cmd) {
        if (busy || views == null) return;
        String values = views.values().toString();
        boolean leaves = cmd.equals("back") || cmd.startsWith("tab:") || cmd.startsWith("period:")
            || cmd.equals("prev") || cmd.equals("next") || cmd.equals("today") || cmd.startsWith("date:")
            || cmd.equals("reload") || cmd.equals("copy") || cmd.equals("restore") || cmd.startsWith("page:");
        boolean consumes = cmd.equals("save") || cmd.equals("except") || cmd.startsWith("unexcept:")
            || cmd.equals("settings") || cmd.equals("notes") || cmd.equals("plan") || cmd.equals("simulate") || cmd.equals("simple")
            || cmd.equals("pdf") || cmd.equals("print") || cmd.equals("backup")
            || cmd.equals("apply_print") || cmd.startsWith("omit:") || cmd.startsWith("up:") || cmd.startsWith("down:");
        if ((leaves && views.draft) || (!consumes && views.changed())) {
            dialog("Descartar as edições pendentes e continuar?", () -> run(cmd, values));
        } else run(cmd, values);
    }
    private void dialog(String message, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(message).setNegativeButton("Cancelar", null)
            .setPositiveButton("Confirmar", (d,i) -> yes.run()).show();
    }
    private void fail(String message) {
        AlertDialog.Builder box = new AlertDialog.Builder(this).setTitle("Rotina").setMessage(message);
        if (views == null) box.setPositiveButton("Tentar novamente", (d,i) -> run("view","{}"))
            .setNegativeButton("Fechar", (d,i) -> finish());
        else box.setPositiveButton("Fechar", null);
        box.show();
    }
    private void lock(boolean on) {
        busy = on;
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
    }
    private JSONObject call(String cmd, String values) throws JSONException {
        return new JSONObject(dispatch(db, cache.getAbsolutePath(), cmd, values));
    }
    private void run(String cmd, String values) {
        if (busy) return;
        lock(true);
        ++generation;
        final int scroll = (views != null && (cmd.startsWith("tick:") || cmd.startsWith("done:")
            || cmd.startsWith("plus:") || cmd.startsWith("minus:")
            || cmd.startsWith("up:") || cmd.startsWith("down:") || cmd.startsWith("omit:")
            || cmd.equals("except") || cmd.startsWith("unexcept:"))) ? views.scroll.getScrollY() : 0;
        WORKER.execute(() -> {
            try {
                JSONObject result = call(cmd, values);
                if (result.has("draw")) PrintFile.render(new File(cache,result.getString("name")),result.getJSONArray("draw"));
                runOnUiThread(() -> show(result, scroll));
            } catch (Exception error) { report("Não foi possível concluir a ação. Confira os dados e tente novamente."); }
        });
    }
    private void report(String message) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) { lock(false); fail(message); }
        });
    }
    private void show(JSONObject data, int scroll) {
        if (isDestroyed() || isFinishing()) return;
        lock(false);
        try {
            if (data.has("error")) { fail(data.getString("error")); return; }
            if (data.has("confirm")) { dialog(data.getString("confirm"), () -> run("confirm","{}")); return; }
            if (data.has("exit")) { finish(); return; }
            if (data.has("document")) { document(data.getString("document"),data.getString("name")); return; }
            Views next = new Views(this);
            next.build(data);
            views = next;
            setContentView(next.root);
            next.root.requestApplyInsets();
            next.scroll.post(() -> next.scroll.scrollTo(0, scroll));
            if (next.capacity != null) measureLater();
            String msg = data.optString("message");
            if (!msg.isEmpty()) Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        } catch (Exception e) { fail("Não foi possível exibir a tela ou abrir o serviço solicitado."); }
    }

    void measureLater() {
        final int request = ++generation;
        handler.postDelayed(() -> {
            if (generation != request || busy || isDestroyed() || views == null || views.capacity == null) return;
            String fields = views.values().toString();
            WORKER.execute(() -> {
                try {
                    JSONObject result = call("measure",fields);
                    runOnUiThread(() -> {
                        if (generation == request && !isDestroyed()) views.measure(result);
                    });
                } catch (JSONException ignored) { report("Confira as cotas."); }
            });
        },120);
    }

    private void document(String action, String name) throws Exception {
        if ("print".equals(action)) {
            PrintManager printer = getSystemService(PrintManager.class);
            if (printer == null) { fail("Serviço de impressão indisponível. Salve o PDF."); return; }
            printer.print(name, new PrintFile(new File(cache, name)), new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build());
            return;
        }
        boolean open = "import".equals(action);
        Intent intent = new Intent(open ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(open ? "*/*" : ("pdf".equals(action) ? "application/pdf" : "application/octet-stream"));
        if (!open) intent.putExtra(Intent.EXTRA_TITLE, name);
        pendingFile = name;
        startActivityForResult(intent,open ? OPEN : SAVE);
    }
    @Override protected void onActivityResult(int code, int status, Intent intent) {
        super.onActivityResult(code,status,intent);
        if ((code != OPEN && code != SAVE) || status != RESULT_OK || intent == null || pendingFile == null) return;
        Uri uri = intent.getData();
        if (uri == null || !"content".equals(uri.getScheme())) { fail("Escolha um documento válido."); return; }
        File file = new File(cache,pendingFile);
        pendingFile = null;
        lock(true);
        WORKER.execute(() -> {
            boolean open = code == OPEN;
            try {
                try (InputStream in = open ? getContentResolver().openInputStream(uri) : new FileInputStream(file);
                     OutputStream out = open ? new FileOutputStream(file) : getContentResolver().openOutputStream(uri, "wt")) {
                    if (in == null || out == null) throw new IOException();
                    long total = 0;
                    byte[] buffer = new byte[65536];
                    for (int read; (read = in.read(buffer)) != -1;) {
                        total += read;
                        if (open && total > 64L*1024*1024) throw new IOException();
                        out.write(buffer,0,read);
                    }
                }
                if (open) {
                    JSONObject result = call("preview","{}");
                    runOnUiThread(() -> show(result,0));
                } else runOnUiThread(() -> {
                    if (!isDestroyed()) { lock(false); Toast.makeText(this,"Arquivo salvo.",Toast.LENGTH_LONG).show(); }
                });
            } catch (Exception e) {
                report(open ? "Não foi possível importar a cópia. Verifique o arquivo e o limite de 64 MiB." : "Falha ao salvar. Confira o destino.");
            }
        });
    }
}
