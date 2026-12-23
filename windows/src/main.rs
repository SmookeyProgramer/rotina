#![windows_subsystem = "windows"]
mod app;
mod db;
mod edit;
mod form;
mod generate;
mod model;
mod native;
mod paper;
#[cfg(test)]
mod tests;
mod theme;
mod trial;
mod zones;
use anyhow::{Context, Result};
use eframe::egui;
use std::path::PathBuf;
fn run() -> Result<()> {
    let home = PathBuf::from(
        std::env::var_os("LOCALAPPDATA").context("Pasta de dados locais não encontrada.")?,
    )
    .join("Rotina");
    let args: Vec<_> = std::env::args_os().collect();
    let test = args.get(1).is_some_and(|v| v == "--ensaio");
    let dir = if test {
        PathBuf::from(
            args.get(2)
                .context("Indique uma nova pasta para o ensaio.")?,
        )
    } else {
        home.clone()
    };
    if test {
        std::fs::create_dir(&dir)?
    } else {
        std::fs::create_dir_all(&dir)?
    }
    let path = dir.join("rotina.db");
    if test {
        trial::sample(&path, &dir)?;
    }
    let icon = theme::emblem();
    let size = if test && args.get(3).is_some_and(|v| v == "--compacto") {
        [890., 555.]
    } else {
        [1150., 755.]
    };
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_icon(icon)
            .with_inner_size(size)
            .with_min_inner_size([890., 555.])
            .with_title("Rotina"),
        ..Default::default()
    };
    eframe::run_native(
        "Rotina",
        options,
        Box::new(move |cc| {
            theme::install(&cc.egui_ctx);
            Ok(Box::new(app::App::new(
                cc.egui_ctx.clone(),
                path,
                test.then_some(dir),
            )))
        }),
    )
    .map_err(|e| anyhow::anyhow!("{e}"))?;
    Ok(())
}
fn main() {
    if let Err(e) = run() {
        if std::env::args_os().nth(1).is_some() {
            if let Some(out) = std::env::var_os("ROTINA_ERRO") {
                let _ = std::fs::write(out, format!("{e:#}"));
            }
        } else {
            native::error(&format!("{e:#}"))
        }
        std::process::exit(1)
    }
}
