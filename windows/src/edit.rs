pub use crate::form::*;
use crate::model::Id;
use crate::model::*;
use crate::theme::{BLACK, GOLD};
use anyhow::{ensure, Result};
use eframe::egui::*;
pub fn field(ui: &mut Ui, label: &str, v: &mut String, width: f32) -> Response {
    ui.vertical(|ui| {
        ui.label(label);
        ui.add(TextEdit::singleline(v).desired_width(width).hint_text(
            if label.contains("Data") || label.contains("Vigente") {
                "dd/mm/aaaa"
            } else {
                ""
            },
        ))
    })
    .inner
}
pub fn select(ui: &mut Ui, key: &str, i: &mut usize, names: &[&str]) {
    ComboBox::from_id_salt(key)
        .selected_text(names[*i])
        .show_ui(ui, |ui| {
            for (j, n) in names.iter().enumerate() {
                ui.selectable_value(i, j, *n);
            }
        });
}
pub fn category(ui: &mut Ui, data: &Data, id: &mut Id, allow_none: bool) {
    ui.label("Categoria");
    ComboBox::from_id_salt("categoria")
        .width(223.)
        .selected_text(data.cat(*id))
        .show_ui(ui, |ui| {
            if allow_none {
                ui.selectable_value(id, 0, "Tarefas avulsas");
            }
            for c in data.cats.values() {
                if c.id == *id || !c.archived {
                    ui.selectable_value(id, c.id, &c.name);
                }
            }
        });
}
pub fn accent(ui: &mut Ui, label: &str) -> bool {
    ui.add(
        Button::new(RichText::new(label).color(BLACK).strong())
            .fill(GOLD)
            .stroke(Stroke::NONE)
            .min_size(vec2(74., 36.)),
    )
    .clicked()
}
pub fn color(hex: &str) -> Color32 {
    Color32::from_hex(hex).unwrap_or(GOLD)
}
pub fn dot(ui: &mut Ui, c: &Cat) {
    let (rect, _) = ui.allocate_exact_size(vec2(13., 20.), Sense::hover());
    ui.painter().circle(
        rect.center(),
        5.,
        color(&c.color),
        Stroke::new(0.8_f32, Color32::from_white_alpha(110)),
    );
}
fn weekly(ui: &mut Ui, days: &mut [bool; 7], times: &str) {
    ui.label("Dias por semana · escolha a quantidade e ajuste os dias");
    ui.horizontal_wrapped(|u| {
        for (i, &mask) in PRESETS.iter().enumerate() {
            if u.selectable_label(
                day_mask(days).count_ones() == (i + 1) as u32,
                format!("{}", i + 1),
            )
            .clicked()
            {
                *days = std::array::from_fn(|j| mask & (1 << j) != 0);
            }
        }
    });
    ui.horizontal_wrapped(|u| {
        for (i, d) in days.iter_mut().enumerate() {
            u.checkbox(d, DAYS[i]);
        }
    });
    if let Ok(n) = quantity(times) {
        let total = n * day_mask(days).count_ones() as i32;
        ui.colored_label(
            GOLD,
            format!("{total}x na semana ativa · {n}x em cada dia marcado"),
        );
    }
}
impl Form {
    pub fn display(&mut self, ui: &mut Ui, data: &Data) {
        let simple = matches!(
            self.what,
            What::Transfer(_) | What::Done(_) | What::Split(_)
        );
        if !simple {
            field(ui, "Título", &mut self.name, 400.);
        }
        if !matches!(self.what, What::Cat(_) | What::Done(_) | What::Split(_)) {
            category(ui, data, &mut self.cat, matches!(self.what, What::Task(_)))
        }
        match &mut self.what {
            What::Transfer(id) => {
                ui.label(format!(
                    "Os registros de {} serão mantidos na nova categoria.",
                    data.cat(*id)
                ));
            }
            What::Cat(c) => {
                ui.horizontal(|ui| {
                    ui.label("Cor");
                    let mut rgb = color(&c.color);
                    if ui.color_edit_button_srgba(&mut rgb).changed() {
                        c.color = format!("#{:02X}{:02X}{:02X}", rgb.r(), rgb.g(), rgb.b())
                    }
                    ui.label(&c.color);
                    ui.checkbox(&mut self.flag, "Arquivada");
                });
                ui.label("Janela preferida opcional · hh:mm");
                ui.horizontal(|u| {
                    field(u, "Início", &mut self.start, 130.);
                    field(u, "Fim", &mut self.end, 130.);
                });
                ui.horizontal(|u| {
                    field(u, "Mínimo (min)", &mut self.duration, 130.);
                    field(u, "Máximo (min)", &mut self.max, 130.);
                });
            }
            What::Task(t) => {
                ui.weak(
                    "Faça a tarefa ao longo do dia. A duração é opcional e não reserva horário.",
                );
                ui.horizontal(|u| {
                    u.label("Repetição");
                    select(u, "frequencia", &mut self.frequency, &FREQUENCIES);
                });
                if self.frequency > 0 {
                    ui.horizontal_wrapped(|u| {
                        field(u, "Vezes por dia", &mut self.times, 104.);
                        if self.frequency >= 2 {
                            field(u, "Repetir a cada", &mut self.interval, 110.);
                            u.label(FREQUENCIES[self.frequency]);
                        }
                    });
                    ui.horizontal_wrapped(|u| {
                        field(u, "Data inicial", &mut self.since, 140.);
                        if self.frequency >= 2 {
                            field(u, "Até (opcional)", &mut self.until, 140.);
                        }
                    });
                    if self.frequency == 3 {
                        weekly(ui, &mut self.days, &self.times);
                    }
                    ui.weak(
                        "A duração vale para cada execução. Registre o progresso na checklist.",
                    );
                }
                ui.horizontal(|u| {
                    field(u, "Duração · min ou h:mm", &mut self.duration, 160.);
                    if t.p.kind != 0 && self.frequency == 0 {
                        field(u, "Data opcional", &mut self.date, 128.);
                    }
                });
                ui.horizontal(|u| {
                    u.label("Ícone");
                    select(
                        u,
                        "icone",
                        &mut self.icon,
                        &[
                            "Nenhum",
                            "[*] Destaque",
                            "[!] Prioridade",
                            "[>] Ação",
                            "[@] Contato",
                            "[+] Extra",
                        ],
                    );
                    if self.frequency == 0 {
                        u.checkbox(&mut self.flag, "Concluída");
                    }
                });
            }
            What::Block(_) => {
                field(ui, "Data", &mut self.date, 145.);
                ui.checkbox(&mut self.locked, "Travar na regeneração");
            }
            What::Split(b) => {
                ui.label(range(b.t, b.n));
                field(ui, "Primeira parte (min)", &mut self.duration, 130.);
            }
            What::Done(_) => {
                ui.checkbox(&mut self.flag, "Informar início e fim reais");
                if self.flag {
                    for i in 0..2 {
                        ui.push_id(i, |u| {
                            u.horizontal(|u| {
                                if i == 0 {
                                    field(u, "Data de início", &mut self.date, 120.);
                                    field(u, "Início", &mut self.start, 75.);
                                } else {
                                    field(u, "Data de fim", &mut self.until, 120.);
                                    field(u, "Fim", &mut self.end, 75.);
                                }
                                field(u, "Fuso", &mut self.zone[i], 180.);
                            });
                            u.horizontal(|u| {
                                u.label("Hora repetida");
                                select(
                                    u,
                                    "fuso",
                                    &mut self.offset[i],
                                    &["Automático", "Primeira", "Segunda"],
                                );
                            });
                        });
                    }
                    if ui.button("Fim agora").clicked() {
                        self.end = clock(now_minutes());
                        self.until = date(today());
                        self.zone[1] = crate::zones::local_name();
                    }
                } else {
                    field(ui, "Tempo realizado (min)", &mut self.duration, 145.);
                }
            }
            What::Series(s) => {
                ui.checkbox(&mut self.flexible, "Sem horário");
                if self.flexible {
                    ui.weak("Aparece na agenda e na checklist para concluir ao longo do dia, sem reservar tempo.");
                }
                ui.horizontal(|u| {
                    field(u, "Vezes por dia", &mut self.times, 105.);
                    field(u, "Repetir a cada", &mut self.duration, 110.);
                    u.vertical(|u| {
                        u.label("Unidade");
                        select(
                            u,
                            "unidade",
                            &mut self.unit,
                            &["Dias", "Semanas", "Meses", "Anos"],
                        )
                    });
                });
                if self.unit == 1 {
                    weekly(ui, &mut self.days, &self.times);
                } else {
                    ui.label("A data inicial define o ciclo. Em meses mais curtos, vale o último dia disponível.");
                }
                let active = s.id > 0 && s.start < today();
                if active {
                    ui.checkbox(
                        &mut self.flag,
                        format!(
                            "Manter o ciclo de {} se a frequência continuar igual",
                            date(s.base)
                        ),
                    );
                    ui.weak("A programação anterior será preservada até ontem.");
                }
                ui.horizontal(|u| {
                    u.add_enabled_ui(!active || !self.flag, |u| {
                        field(u, "Vigente desde", &mut self.date, 142.);
                    });
                    field(u, "Até (opcional)", &mut self.until, 138.);
                });
                ui.collapsing(
                    format!("Exceções por data ({})", s.exceptions.len()),
                    |ui| {
                        ui.weak("Uma exceção marca um horário específico ou cancela as ocorrências da data.");
                        let mut remove = None;
                        for (d, h) in &s.exceptions {
                            ui.push_id(d, |ui| {
                                ui.horizontal(|u| {
                                    u.label(date(*d));
                                    u.label(h.map_or("Cancelada".into(), |(t, n)| range(t, n)));
                                    if *d >= today() || !active {
                                        if u.button("Remover").clicked() {
                                            remove = Some(*d)
                                        }
                                    }
                                });
                            });
                        }
                        if let Some(d) = remove {
                            s.exceptions.remove(&d);
                        }
                        ui.horizontal(|u| {
                            field(u, "Data da exceção", &mut self.exdate, 130.);
                            u.checkbox(&mut self.cancel, "Cancelar neste dia");
                        });
                        if !self.cancel {
                            ui.horizontal(|u| {
                                field(u, "De", &mut self.exfrom, 90.);
                                field(u, "Até", &mut self.exto, 90.);
                            });
                        }
                        if ui.button("Adicionar exceção").clicked() {
                            let save = (|| -> Result<()> {
                                let d = parse_day(&self.exdate)?;
                                ensure!(!active || d >= today(), "Escolha uma data futura.");
                                let v = if self.cancel {
                                    None
                                } else {
                                    let (t, n) = hours(&self.exfrom, &self.exto, false)?;
                                    ok_step(data, t, n)?;
                                    Some((t, n))
                                };
                                s.exceptions.insert(d, v);
                                Ok(())
                            })();
                            self.err = save.err().map(|e| e.to_string()).unwrap_or_default();
                        }
                    },
                );
            }
        }
        if matches!(self.what, What::Block(_))
            || (matches!(self.what, What::Series(_)) && !self.flexible)
        {
            ui.horizontal(|u| {
                field(u, "Início", &mut self.start, 95.);
                u.add_enabled_ui(!self.full, |u| {
                    field(u, "Fim", &mut self.end, 95.);
                });
                u.checkbox(&mut self.full, "Dia completo");
            });
            ui.weak("Um fim anterior ao início indica o dia seguinte.");
            if matches!(self.what, What::Series(_)) && quantity(&self.times).is_ok_and(|n| n > 1) {
                field(ui, "Outros inícios · hh:mm, hh:mm", &mut self.extra, 360.);
                ui.weak(
                    "Deixe vazio para distribuir após o primeiro horário. A duração é a mesma.",
                );
                if let Ok((t, n)) = hours(&self.start, &self.end, self.full) {
                    if let Ok(extra) = self.fixed_times(data, t, n) {
                        ui.colored_label(
                            GOLD,
                            std::iter::once(t)
                                .chain(extra)
                                .map(|m| range(m, n))
                                .collect::<Vec<_>>()
                                .join("   ·   "),
                        );
                    }
                }
            }
        }
        if matches!(self.what, What::Block(_) | What::Task(_)) {
            ui.label("Anotação");
            ui.add(
                TextEdit::multiline(&mut self.note)
                    .desired_width(410.)
                    .desired_rows(3),
            );
        }
    }
}
