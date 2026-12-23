use crate::paper::{primitives, Item, Page};
use anyhow::{ensure, Result};
use std::{
    mem::{size_of, zeroed},
    os::windows::ffi::OsStringExt,
    path::PathBuf,
};
use windows_sys::Win32::{
    Foundation::GlobalFree,
    Graphics::Gdi::*,
    Storage::Xps::*,
    UI::{
        Controls::Dialogs::*,
        WindowsAndMessaging::{GetForegroundWindow, MessageBoxW, MB_ICONERROR},
    },
};
fn wide(s: &str) -> Vec<u16> {
    s.encode_utf16().chain([0]).collect()
}
pub fn error(s: &str) {
    unsafe {
        MessageBoxW(
            std::ptr::null_mut(),
            wide(s).as_ptr(),
            wide("Rotina").as_ptr(),
            MB_ICONERROR,
        );
    }
}
pub fn choose(name: &str, ext: &str) -> Option<PathBuf> {
    let mut buf = vec![0u16; 32768];
    let n = wide(name);
    buf[..n.len()].copy_from_slice(&n);
    let filter = wide(&format!("Rotina (*.{ext})\0*.{ext}\0"));
    let suffix = wide(ext);
    unsafe {
        let mut f: OPENFILENAMEW = zeroed();
        f.lStructSize = size_of::<OPENFILENAMEW>() as u32;
        f.hwndOwner = GetForegroundWindow();
        f.lpstrFilter = filter.as_ptr();
        f.lpstrDefExt = suffix.as_ptr();
        f.lpstrFile = buf.as_mut_ptr();
        f.nMaxFile = buf.len() as u32;
        f.Flags = OFN_NOCHANGEDIR | OFN_PATHMUSTEXIST;
        let ok = if name.is_empty() {
            f.Flags |= OFN_FILEMUSTEXIST;
            GetOpenFileNameW(&mut f)
        } else {
            GetSaveFileNameW(&mut f)
        };
        if ok == 0 {
            return None;
        }
    }
    let end = buf.iter().position(|v| *v == 0)?;
    Some(std::ffi::OsString::from_wide(&buf[..end]).into())
}
pub fn print(pages: &[Page]) -> Result<bool> {
    unsafe {
        let mut dialog: PRINTDLGW = zeroed();
        dialog.lStructSize = size_of::<PRINTDLGW>() as u32;
        dialog.hwndOwner = GetForegroundWindow();
        dialog.Flags = PD_RETURNDC | PD_NOSELECTION | PD_USEDEVMODECOPIESANDCOLLATE;
        dialog.nMinPage = 1;
        dialog.nFromPage = 1;
        dialog.nCopies = 1;
        dialog.nMaxPage = u16::try_from(pages.len())?;
        dialog.nToPage = dialog.nMaxPage;
        let ok = PrintDlgW(&mut dialog);
        if !dialog.hDevMode.is_null() {
            GlobalFree(dialog.hDevMode);
        }
        if !dialog.hDevNames.is_null() {
            GlobalFree(dialog.hDevNames);
        }
        if ok == 0 {
            ensure!(
                CommDlgExtendedError() == 0,
                "Falha ao abrir a lista de impressoras."
            );
            return Ok(false);
        }
        render_job(pages, dialog, None)
    }
}
fn render_job(pages: &[Page], dialog: PRINTDLGW, output: Option<&[u16]>) -> Result<bool> {
    unsafe {
        let dc = dialog.hDC;
        ensure!(!dc.is_null(), "Impressora indisponível.");
        let result = (|| -> Result<bool> {
            let mut doc: DOCINFOW = zeroed();
            doc.cbSize = size_of::<DOCINFOW>() as i32;
            let name = wide("Planejamento · Rotina");
            doc.lpszDocName = name.as_ptr();
            if let Some(path) = output {
                doc.lpszOutput = path.as_ptr();
            }
            ensure!(
                StartDocW(dc, &doc) > 0,
                "Não foi possível iniciar a impressão."
            );
            let w = GetDeviceCaps(dc, HORZRES as i32) as f32;
            let h = GetDeviceCaps(dc, VERTRES as i32) as f32;
            let scale = (GetDeviceCaps(dc, PHYSICALWIDTH as i32) as f32 / 595.276)
                .min(GetDeviceCaps(dc, PHYSICALHEIGHT as i32) as f32 / 841.89)
                .min(w / 512.)
                .min(h / 760.);
            let x = |v: f32| ((v - 297.638) * scale + w / 2.).round() as i32;
            let y = |v: f32| ((v - 420.945) * scale + h / 2.).round() as i32;
            for (i, page) in pages.iter().enumerate() {
                if dialog.Flags & PD_PAGENUMS != 0
                    && (i + 1 < dialog.nFromPage as usize || i + 1 > dialog.nToPage as usize)
                {
                    continue;
                }
                ensure!(StartPage(dc) > 0, "Página indisponível.");
                SetTextAlign(dc, TA_BASELINE);
                for item in primitives(page) {
                    match item {
                        Item::Text(a, b, sz, s) => {
                            let font = CreateFontW(
                                -(sz * scale).round() as i32,
                                0,
                                0,
                                0,
                                400,
                                0,
                                0,
                                0,
                                DEFAULT_CHARSET as u32,
                                0,
                                0,
                                0,
                                0,
                                wide("Courier New").as_ptr(),
                            );
                            ensure!(!font.is_null(), "Fonte indisponível.");
                            let old = SelectObject(dc, font);
                            let text = wide(&s);
                            let ok =
                                TextOutW(dc, x(a), y(b), text.as_ptr(), (text.len() - 1) as i32);
                            SelectObject(dc, old);
                            DeleteObject(font);
                            ensure!(ok != 0, "Falha de impressão.");
                        }
                        Item::Rule(a, b, c, d) => {
                            MoveToEx(dc, x(a), y(b), std::ptr::null_mut());
                            LineTo(dc, x(c), y(d));
                        }
                        _ => (),
                    }
                }
                ensure!(EndPage(dc) > 0, "Impressão interrompida.");
            }
            ensure!(EndDoc(dc) > 0, "Não foi possível concluir a impressão.");
            Ok(true)
        })();
        if result.is_err() {
            AbortDoc(dc);
        }
        DeleteDC(dc);
        result
    }
}

#[test]
#[ignore = "Exige o driver virtual Microsoft Print to PDF"]
fn virtual_printer() -> Result<()> {
    let dir = std::env::temp_dir().join(format!(
        "RotinaPrint-{}",
        chrono::Local::now().timestamp_micros()
    ));
    std::fs::create_dir(&dir)?;
    let base = dir.join("test.db");
    crate::trial::sample(&base, &dir)?;
    let data = crate::db::load(&crate::db::open(&base)?)?;
    let p = crate::model::Period::daily(crate::model::today());
    let blocks = data.projected(p);
    let pages = crate::paper::layout(&data, p, &blocks, &crate::paper::draft(&data, p, &blocks))?;
    let file = dir.join("Impressao.pdf");
    let out = wide(file.to_str().unwrap());
    unsafe {
        let mut dialog: PRINTDLGW = zeroed();
        dialog.hDC = CreateDCW(
            wide("WINSPOOL").as_ptr(),
            wide("Microsoft Print to PDF").as_ptr(),
            std::ptr::null(),
            std::ptr::null(),
        );
        ensure!(
            render_job(&pages, dialog, Some(&out))?,
            "Impressão interrompida."
        );
    }
    for _ in 0..100 {
        if std::fs::read(&file).is_ok_and(|v| v.starts_with(b"%PDF") && v.len() > 500) {
            println!("Impressão virtual em {}", file.display());
            return Ok(());
        }
        std::thread::sleep(std::time::Duration::from_millis(100));
    }
    anyhow::bail!("O driver não gerou o PDF.")
}
