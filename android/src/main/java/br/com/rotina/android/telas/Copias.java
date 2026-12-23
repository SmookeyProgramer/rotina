package br.com.rotina.android.telas;

import android.content.Intent;
import android.net.Uri;
import br.com.rotina.android.sqlite.Banco;
import br.com.rotina.core.persistencia.Backup;
import java.io.*;
import java.time.LocalDate;

/** O seletor concede acesso apenas ao documento escolhido pelo usuário. */
final class Copias {
    static final int SALVAR = 701, ABRIR = 702;
    private final MainActivity app;

    Copias(MainActivity app) { this.app = app; }

    void exportar() {
        solicitar(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, "Rotina-" + LocalDate.now() + ".db"), SALVAR);
    }

    void importar() {
        solicitar(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), ABRIR);
    }

    private void solicitar(Intent intent, int pedido) {
        if (app.ocupada) return;
        try {
            app.startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, true), pedido);
        } catch (android.content.ActivityNotFoundException e) {
            throw new IllegalStateException("BACKUP_ERRO", e);
        }
    }

    void selecionado(int pedido, Uri arquivo) {
        if (!"content".equals(arquivo.getScheme())) {
            app.aviso(app.t("BACKUP_ERRO"));
            return;
        }
        if (pedido == SALVAR) {
            app.executar(db -> {
                try (OutputStream out = app.getContentResolver().openOutputStream(arquivo, "wt")) {
                    if (out == null) throw new IOException();
                    new Backup(db, app.getNoBackupFilesDir().toPath()).exportar(out);
                    return true;
                } catch (IOException | SecurityException e) { throw new IllegalStateException("BACKUP_ERRO", e); }
            }, ok -> app.aviso(app.t("backupSalvo")));
        } else {
            app.executar(db -> ler(db, arquivo, null), previa ->
                    new Ui(app).confirmar(app.t("confirmarBackup", previa.resumo()), () ->
                            app.executar(db -> ler(db, arquivo, previa), ok -> app.restaurado())));
        }
    }

    private Backup.Previa ler(Banco db, Uri arquivo, Backup.Previa previa) {
        try (InputStream in = app.getContentResolver().openInputStream(arquivo)) {
            if (in == null) throw new IOException();
            Backup backup = new Backup(db, app.getNoBackupFilesDir().toPath());
            if (previa == null) return backup.examinar(in);
            backup.restaurar(in, previa);
            return previa;
        } catch (IOException | SecurityException e) { throw new IllegalStateException("BACKUP_ERRO", e); }
    }
}
