use crate::{
    db::{Action, Store},
    edit::*,
    generate::{generate, generate_mode, without_time, Proposal},
    model::{Id, *},
    native,
    paper::{self, Item, Line},
};
use anyhow::{Context as _, Result};
use eframe::egui::*;
use std::{
    path::PathBuf,
    sync::{
        mpsc::{self, Receiver, Sender},
        Arc,
    },
};
const NAV: [&str; 10] = [
    "Hoje",
    "Semana",
    "Mês",
    "Categorias",
    "Organogramas",
    "Checklist",
    "Compromissos fixos",
    "Gerar cronograma",
    "Impressão",
    "Ajustes",
];
use crate::theme::*;
fn card(ui: &mut Ui, body: impl FnOnce(&mut Ui)) {
    Frame::new()
        .fill(ui.visuals().panel_fill)
        .stroke(Stroke::new(
            1.0_f32,
            ui.visuals().widgets.noninteractive.bg_stroke.color,
        ))
        .corner_radius(10)
        .inner_margin(17)
        .show(ui, |u| {
            u.set_width(u.available_width());
            body(u);
        });
    ui.add_space(5.);
}
fn tip(ui: &mut Ui, t: impl Into<String>) {
    ui.label(RichText::new(t.into()).size(13.5).color(ASH));
}
fn metric(ui: &mut Ui, k: &str, s: String, width: f32, highlight: bool) {
    let (r, _) = ui.allocate_exact_size(vec2(width, 60.), Sense::hover());
    let p = ui.painter();
    p.text(
        r.left_top(),
        Align2::LEFT_TOP,
        k,
        FontId::proportional(14.),
        ASH,
    );
    p.text(
        r.left_bottom(),
        Align2::LEFT_BOTTOM,
        s,
        serif(26.),
        if highlight { GOLD } else { IVORY },
    );
}
fn pct(a: i32, b: i32) -> String {
    if b == 0 {
        return "—".into();
    }
    let n = (a as i64 * 1000 + (b / 2 * a.signum()) as i64) / (b as i64);
    format!(
        "{}{},{}%",
        if n < 0 { "−" } else { "" },
        n.abs() / 10,
        n.abs() % 10
    )
}
fn picker(ui: &mut Ui, d: &mut Day, w: i32, typed: &mut String, error: &mut String) {
    let id = ui.make_persistent_id("cal");
    let mut x = ui.data_mut(|a| a.get_temp::<Day>(id)).unwrap_or(*d);
    let r = ui.menu_button("Calendário", |u| {
        u.horizontal(|ui| {
            let field = ui.add(
                TextEdit::singleline(typed)
                    .desired_width(124.)
                    .hint_text("dd/mm/aaaa"),
            );
            if ui.button("Ir para data").clicked()
                || field.lost_focus() && ui.input(|i| i.key_pressed(Key::Enter))
            {
                match parse_day(typed) {
                    Ok(day) => {
                        *d = day;
                        error.clear();
                        ui.close_menu();
                    }
                    Err(e) => *error = e.to_string(),
                }
            }
        });
        u.separator();
        u.horizontal(|u| {
            if u.button("‹").clicked() {
                x = month(x, -1)
            }
            u.strong(Period::new(2, x, w).name());
            if u.button("›").clicked() {
                x = month(x, 1)
            }
        });
        let a = week(first(x), w);
        Grid::new("dias")
            .spacing([2., 2.])
            .min_col_width(28.)
            .show(u, |u| {
                for i in 0..7 {
                    u.small(DAYS[((w - 1 + i) % 7) as usize]);
                }
                u.end_row();
                for i in 0..42 {
                    let v = day(a, i);
                    let label = RichText::new(v.format("%d").to_string());
                    if u.selectable_label(
                        v == *d,
                        if first(v) == first(x) {
                            label
                        } else {
                            label.weak()
                        },
                    )
                    .clicked()
                    {
                        *d = v;
                        u.close_menu()
                    }
                    if i % 7 == 6 {
                        u.end_row()
                    }
                }
            });
    });
    if r.inner.is_some() {
        ui.data_mut(|a| a.insert_temp(id, x))
    } else {
        ui.data_mut(|a| a.remove::<Day>(id))
    }
}
type Answer = (Action, Result<(Arc<Data>, Option<String>)>);
#[derive(Default)]
struct Pending {
    options: Map<Period, PlanOptions>,
    notes: Map<Day, String>,
    edits: Map<Period, Map<Id, String>>,
}

impl Pending {
    fn warning(&self, a: &Action) -> &'static str {
        match a {
            Action::Restore if !self.notes.is_empty() || !self.edits.is_empty() =>
                " A restauração descarta anotações e cotas ainda não salvas.",
            Action::RemoveCat(_, Some(_)) if !self.edits.is_empty() =>
                " A transferência usa as cotas salvas. Edições nas cotas da origem e nas que receberem horas serão descartadas.",
            Action::RemoveCat(_, None) if !self.edits.is_empty() =>
                " Edições nas cotas da categoria excluída serão descartadas.",
            Action::Undo | Action::Refresh if !self.edits.is_empty() =>
                " As cotas em edição serão mantidas apenas para as categorias que continuarem na agenda.",
            Action::Plan(p, None) if self.edits.contains_key(p) =>
                " As cotas em edição deste período também serão descartadas.",
            _ => "",
        }
    }

    fn saved(&mut self, a: &Action, before: Option<&Data>, current: &Data) {
        match a {
            Action::Note(d, value) if self.notes.get(d) == Some(value) => {
                self.notes.remove(d);
            }
            Action::Plan(p, _) | Action::Schedule(p, _, _) => {
                self.edits.remove(p);
                self.options.remove(p);
                for (&other, options) in &mut self.options {
                    for i in 0..other.days() {
                        let d = day(other.start, i);
                        if p.contains(d)
                            && before.is_some_and(|b| {
                                b.days_off.contains(&d) != current.days_off.contains(&d)
                            })
                        {
                            if current.days_off.contains(&d) {
                                options.off.insert(i);
                            } else {
                                options.off.remove(&i);
                            }
                        }
                    }
                }
            }
            Action::Restore => *self = Self::default(),
            Action::RemoveCat(..) | Action::Undo | Action::Refresh => {
                self.options.clear();
                // The form also holds the original text of untouched fields.
                // Reload those fields from the new totals on the next render.
                self.edits.retain(|period, fields| {
                    let old = before.and_then(|data| data.plans.get(period));
                    let new = current.plans.get(period);
                    fields.retain(|id, text| {
                        let original = old.and_then(|q| q.get(id)).copied().unwrap_or(0);
                        let now = new.and_then(|q| q.get(id)).copied().unwrap_or(0);
                        let input = if text.is_empty() {
                            Some(0)
                        } else {
                            number(text).ok()
                        };
                        current.cats.contains_key(id)
                            && input != Some(original)
                            && input != Some(now)
                            && !(matches!(a, Action::RemoveCat(_, Some(to)) if to == id)
                                && now != original)
                    });
                    !fields.is_empty()
                });
            }
            _ => (),
        }
    }
}

#[cfg(test)]
mod pending_tests {
    use super::*;
    use crate::db;

    #[test]
    fn calendar_and_undo_keep_unrelated_drafts() -> Result<()> {
        let data = db::load(&crate::tests::empty()?)?;
        let d = today();
        let p = Period::new(1, d, data.week);
        let mut pending = Pending::default();
        pending.notes.insert(d, "rascunho".into());
        pending
            .edits
            .insert(p, Map::from([(1, "2:".into()), (2, "1:30".into())]));
        let mut changed = data.clone();
        changed.week = data.week % 7 + 1;
        pending.saved(
            &Action::Settings(data.step, changed.week),
            Some(&data),
            &changed,
        );
        assert_eq!(pending.notes[&d], "rascunho");
        assert_eq!(pending.edits[&p][&1], "2:");
        pending.saved(&Action::Undo, Some(&changed), &data);
        assert_eq!(pending.notes[&d], "rascunho");
        assert_eq!(pending.edits[&p][&2], "1:30");
        assert_eq!(pending.edits[&p][&1], "2:");
        Ok(())
    }

    #[test]
    fn transfer_refreshes_only_affected_quotas() -> Result<()> {
        let mut conn = crate::tests::empty()?;
        let rev = db::revision(&conn)?;
        let p = Period::daily(today());
        let data = db::apply(
            &mut conn,
            &Action::Plan(p, Some(Map::from([(1, 60), (2, 90)]))),
            rev,
        )?;
        let mut pending = Pending::default();
        pending.notes.insert(p.start, "texto".into());
        pending.edits.insert(
            p,
            Map::from([(1, "80".into()), (2, "95".into()), (3, "30".into())]),
        );
        let transfer = Action::RemoveCat(1, Some(2));
        assert!(!pending.warning(&transfer).is_empty());
        let current = db::apply(&mut conn, &transfer, rev)?;
        pending.saved(&transfer, Some(&data), &current);
        assert_eq!(current.plans[&p][&2], 150);
        assert_eq!(pending.edits[&p], Map::from([(3, "30".into())]));
        assert_eq!(pending.notes[&p.start], "texto");
        Ok(())
    }

    #[test]
    fn save_targets_one_draft_and_restore_warns_before_clearing() -> Result<()> {
        let data = db::load(&crate::tests::empty()?)?;
        let d = today();
        let p = Period::daily(d);
        let mut pending = Pending::default();
        pending.notes.insert(d, "nova".into());
        pending.notes.insert(day(d, 1), "outra".into());
        pending.edits.insert(p, Map::from([(1, "60".into())]));
        pending.saved(&Action::Note(d, "antiga".into()), Some(&data), &data);
        assert_eq!(pending.notes[&d], "nova");
        pending.saved(&Action::Note(d, "nova".into()), Some(&data), &data);
        assert!(!pending.notes.contains_key(&d));
        assert_eq!(pending.notes[&day(d, 1)], "outra");
        assert!(!pending.warning(&Action::Plan(p, None)).is_empty());
        pending.saved(&Action::Plan(p, None), Some(&data), &data);
        assert!(pending.edits.is_empty());
        assert!(!pending.warning(&Action::Restore).is_empty());
        pending.saved(&Action::Restore, Some(&data), &data);
        assert!(pending.notes.is_empty());
        assert!(pending.warning(&Action::Restore).is_empty());
        Ok(())
    }
}

#[derive(Clone)]
enum Confirmation {
    Save(Action),
    Copy(Period, Map<Id, String>, PlanOptions),
}

pub struct App {
    send: Sender<Action>,
    recv: Receiver<Answer>,
    data: Option<Arc<Data>>,
    busy: bool,
    undo: bool,
    msg: String,
    error: String,
    screen: usize,
    k: usize,
    date: Day,
    typed: String,
    form: Option<Form>,
    confirm: Option<(Confirmation, String)>,
    show_compare: bool,
    pending: Pending,
    source: String,
    proposal: Option<Proposal>,
    zero: bool,
    draft: Option<Vec<Line>>,
    drafts: Map<Day, Vec<Line>>,
    page: usize,
    zoom: f32,
    step: usize,
    week: usize,
    drag: Option<(Id, i32)>,
    test: Option<(PathBuf, usize, usize)>,
    leaving: bool,
    ask_close: bool,
}
impl App {
    pub fn new(ctx: Context, path: PathBuf, test: Option<PathBuf>) -> Self {
        let (send, req) = mpsc::channel::<Action>();
        let (out, recv) = mpsc::channel();
        let wake = ctx.clone();
        std::thread::spawn(move || {
            let mut store = Store::new(&path);
            while let Ok(a) = req.recv() {
                let v = match &mut store {
                    Ok(s) => s.run(&a).map(|(d, m)| (Arc::new(d), m)),
                    Err(e) => Err(anyhow::anyhow!("{e:#}")),
                };
                if out.send((a, v)).is_err() {
                    break;
                }
                wake.request_repaint();
            }
        });
        send.send(Action::Refresh).ok();
        let d = today();
        Self {
            send,
            recv,
            data: None,
            busy: true,
            undo: false,
            msg: String::new(),
            error: String::new(),
            screen: 0,
            k: 0,
            date: d,
            typed: date(d),
            form: None,
            confirm: None,
            show_compare: false,
            pending: Pending::default(),
            source: date(day(d, -1)),
            proposal: None,
            zero: false,
            draft: None,
            drafts: Map::new(),
            page: 0,
            zoom: 1.,
            step: 2,
            week: 0,
            drag: None,
            test: test.map(|p| (p, 0, 0)),
            leaving: false,
            ask_close: false,
        }
    }
    fn warn_drafts(&self, a: &Action) -> bool {
        !matches!(a, Action::Export(_) | Action::Preview(_))
            && (self.dirty_paper() || !self.drafts.is_empty())
    }
    fn send(&mut self, a: Action) {
        if self.warn_drafts(&a) || !self.pending.warning(&a).is_empty() {
            let question = if matches!(a, Action::Refresh) {
                "Recarregar a agenda?"
            } else {
                "Salvar a alteração?"
            };
            self.ask(a, question)
        } else {
            self.dispatch(a)
        }
    }
    fn dispatch(&mut self, a: Action) {
        if !self.busy {
            self.error.clear();
            self.busy = self.send.send(a).is_ok();
            if !self.busy {
                self.error = "Falha de comunicação com a agenda.".into()
            }
        }
    }
    fn ask(&mut self, a: Action, text: &str) {
        let extra = if self.warn_drafts(&a) {
            " Isso também atualiza a impressão e descarta as edições do rascunho."
        } else {
            ""
        };
        let pending = self.pending.warning(&a);
        self.confirm = Some((Confirmation::Save(a), format!("{text}{pending}{extra}")))
    }
    fn receive(&mut self) {
        while let Ok((a, res)) = self.recv.try_recv() {
            self.busy = false;
            match res {
                Err(e) => self.error = format!("{e:#}"),
                Ok((data, summary)) => {
                    if let Some(msg) = summary {
                        self.ask(Action::Restore, &msg);
                        continue;
                    }
                    self.msg = a.text().into();
                    self.error.clear();
                    self.form = None;
                    self.pending.saved(&a, self.data.as_deref(), &data);
                    if !matches!(a, Action::Export(_)) {
                        self.undo = !matches!(a, Action::Undo | Action::Restore | Action::Refresh);
                        self.proposal = None;
                        self.draft = None;
                        self.drafts.clear();
                        self.page = 0;
                    }
                    self.step = [5, 10, 15, 30]
                        .iter()
                        .position(|v| *v == data.step)
                        .unwrap_or(2);
                    self.week = (data.week - 1) as usize;
                    self.data = Some(data);
                }
            }
        }
    }
    fn go(&mut self, s: usize, k: usize, d: Day) {
        self.keep_draft();
        self.screen = s;
        self.k = match s {
            0..=2 => s,
            8 if k != 1 => 0,
            _ => k,
        };
        self.date = d;
        self.typed = date(d);
        self.msg.clear();
        self.error.clear();
        self.page = 0;
        self.draft = None;
        self.proposal = None;
        self.drag = None;
        self.source = date(day(Period::new(self.k, d, self.week as i32 + 1).start, -1));
    }
    fn nav(&mut self, ctx: &Context) {
        let compact = ctx.screen_rect().height() < 700.;
        SidePanel::left("menu")
            .exact_width(216.)
            .resizable(false)
            .frame(
                Frame::new()
                    .inner_margin(14)
                    .fill(RAIL)
                    .stroke(Stroke::new(1_f32, EDGE)),
            )
            .show(ctx, |ui| {
                if self.busy {
                    ui.disable();
                }
                ui.spacing_mut().item_spacing.y = if compact { 2. } else { 4. };
                ui.add_space(if compact { 0. } else { 10. });
                ui.horizontal(|u| {
                    u.add_space(3.);
                    hourglass(u);
                    u.vertical(|u| {
                        u.spacing_mut().item_spacing.y = 0.;
                        u.label(RichText::new("Rotina").font(serif(28.)).color(IVORY));
                        u.label(
                            RichText::new("ESTO VIR")
                                .font(serif(10.))
                                .extra_letter_spacing(3.5)
                                .color(GOLD),
                        );
                    });
                });
                ui.add_space(if compact { 0. } else { 12. });
                ui.separator();
                for (i, label) in NAV.iter().enumerate() {
                    if [0, 3, 7, 9].contains(&i) {
                        ui.add_space(if compact { 2. } else { 8. });
                        ui.horizontal(|u| {
                            u.add_space(8.);
                            u.label(caption(match i {
                                0 => "Agenda",
                                3 => "Planejamento",
                                7 => "Ferramentas",
                                _ => "Preferências",
                            }));
                        });
                    }
                    let active = i == self.screen;
                    let r = ui.add_sized(
                        [ui.available_width(), if compact { 29. } else { 36. }],
                        Button::new(*label).fill(RAIL).stroke(Stroke::NONE),
                    );
                    let fg = if active {
                        GOLD
                    } else if r.hovered() {
                        IVORY
                    } else {
                        Color32::from_gray(204)
                    };
                    let bg = if active {
                        BRONZE
                    } else if r.hovered() || r.has_focus() {
                        EDGE
                    } else {
                        RAIL
                    };
                    ui.painter().rect_filled(r.rect, 6., bg);
                    if active {
                        ui.painter().rect_filled(
                            Rect::from_center_size(
                                r.rect.left_center() + vec2(1., 0.),
                                vec2(3., 19.),
                            ),
                            2.,
                            GOLD,
                        );
                    }
                    if r.has_focus() {
                        ui.painter().rect_stroke(
                            r.rect,
                            6.,
                            Stroke::new(1_f32, GOLD),
                            StrokeKind::Inside,
                        );
                    }
                    let origin = r.rect.left_center() + vec2(18., 0.);
                    let stroke = Stroke::new(1.45_f32, fg);
                    let paths: &[&[(i8, i8)]] = match i {
                        0..=2 => &[
                            &[(-8, -6), (8, -6), (8, 8), (-8, 8), (-8, -6)],
                            &[(-4, -9), (-4, -4)],
                            &[(4, -9), (4, -4)],
                            &[(-8, -2), (8, -2)],
                        ],
                        3 => &[
                            &[(-8, -8), (0, -8), (9, 1), (1, 9), (-8, 0), (-8, -8)],
                            &[(-4, -4), (-3, -3)],
                        ],
                        4 => &[
                            &[(-8, 7), (-8, 0)],
                            &[(-3, 7), (-3, -6)],
                            &[(2, 7), (2, -2)],
                            &[(7, 7), (7, -8)],
                        ],
                        5 => &[
                            &[(-8, -5), (-6, -3), (-2, -8)],
                            &[(-8, 3), (-6, 5), (-2, 0)],
                            &[(1, -5), (8, -5)],
                            &[(1, 3), (8, 3)],
                        ],
                        6 => &[&[(0, -5), (0, 0), (4, 2)]],
                        7 => &[&[(-7, -8), (8, 0), (-7, 8), (-7, -8)]],
                        8 => &[
                            &[(-5, -3), (-5, -8), (5, -8), (5, -3)],
                            &[(-5, 4), (-8, 4), (-8, -3), (8, -3), (8, 4), (5, 4)],
                            &[(-5, 1), (5, 1), (5, 8), (-5, 8), (-5, 1)],
                        ],
                        _ => &[
                            &[(-8, -4), (8, -4)],
                            &[(-8, 4), (8, 4)],
                            &[(-3, -7), (-3, -1)],
                            &[(3, 1), (3, 7)],
                        ],
                    };
                    if i == 6 {
                        ui.painter().circle_stroke(origin, 8., stroke);
                    }
                    if i < 3 {
                        ui.painter().text(
                            origin + vec2(0., 3.),
                            Align2::CENTER_CENTER,
                            ["1", "7", "M"][i],
                            FontId::proportional(9.),
                            fg,
                        );
                    }
                    for path in paths {
                        ui.painter().add(Shape::line(
                            path.iter()
                                .map(|&(a, b)| origin + vec2(a as f32, b as f32))
                                .collect(),
                            stroke,
                        ));
                    }
                    ui.painter().text(
                        origin + vec2(18., 0.),
                        Align2::LEFT_CENTER,
                        *label,
                        FontId::proportional(14.5),
                        fg,
                    );
                    if r.clicked() {
                        self.go(i, self.k, if i == 0 { today() } else { self.date });
                    }
                }
                if ui.available_height() > 38. {
                    ui.with_layout(Layout::bottom_up(Align::Center), |u| {
                        u.add_space(1.);
                        u.label(
                            RichText::new("MEMENTO MORI")
                                .font(serif(12.))
                                .extra_letter_spacing(2.2)
                                .color(GOLD),
                        );
                        u.add_space(4.);
                        u.separator();
                    });
                }
            });
    }

    fn heading(&mut self, ui: &mut Ui, data: &Data, p: Period) {
        ui.horizontal_wrapped(|u| {
            let title = if self.screen == 0 && self.date != today() {
                "Agenda do dia"
            } else {
                NAV[self.screen]
            };
            u.label(RichText::new(title).font(serif(33.)).color(IVORY));
            u.with_layout(Layout::right_to_left(Align::Center), |u| {
                if self.busy {
                    u.spinner();
                } else {
                    match self.screen {
                        0..=2 | 6 if !data.has_categories() => {
                            if accent(u, "+  Criar categoria") {
                                self.form = Some(Form::new_category())
                            }
                        }
                        0..=2 => {
                            if accent(u, "+  Novo bloco") {
                                self.form = Some(Form::block(data, self.date))
                            }
                            if u.selectable_label(self.show_compare, "Comparar categorias")
                                .clicked()
                            {
                                self.show_compare = !self.show_compare
                            }
                        }
                        3 => {
                            if accent(u, "+  Nova categoria") {
                                self.form = Some(Form::new_category())
                            }
                        }
                        6 => {
                            if accent(u, "+  Novo compromisso") {
                                self.form = Some(Form::fixed(data, self.date))
                            }
                        }
                        4 => {
                            if u.button("Checklist").clicked() {
                                self.go(5, self.k, self.date)
                            }
                        }
                        5 => {
                            if u.button("Impressão").clicked() {
                                self.go(8, self.k, self.date)
                            }
                        }
                        _ => (),
                    }
                }
            });
        });
        ui.add_space(8.);
        if !matches!(self.screen, 3 | 6 | 9) {
            if matches!(self.screen, 4 | 5 | 7) {
                ui.horizontal(|u| {
                    for (i, s) in ["Dia", "Semana", "Mês"].iter().enumerate() {
                        if u.selectable_label(i == self.k, *s).clicked() {
                            self.go(self.screen, i, self.date)
                        }
                    }
                });
            }
            if self.screen == 8 {
                ui.horizontal_wrapped(|u| {
                    for (i, s) in ["Imprimir hoje", "Escolher data", "Imprimir semana"]
                        .iter()
                        .enumerate()
                    {
                        if u.selectable_label(
                            match i {
                                0 => self.k == 0 && self.date == today(),
                                1 => self.k == 0 && self.date != today(),
                                _ => self.k == 1,
                            },
                            *s,
                        )
                        .clicked()
                        {
                            self.go(
                                8,
                                usize::from(i == 2),
                                if i == 0 { today() } else { self.date },
                            )
                        }
                    }
                });
            }
            ui.horizontal_wrapped(|u| {
                for (label, n) in [("‹", -1), ("›", 1)] {
                    if u.button(RichText::new(label).size(19.)).clicked() {
                        self.go(
                            self.screen,
                            self.k,
                            if self.k == 2 {
                                month(self.date, n)
                            } else {
                                day(self.date, n * p.days())
                            },
                        )
                    }
                }
                let date_title = if self.k == 0 {
                    use chrono::Datelike;
                    format!(
                        "{}, {} de {} de {}",
                        [
                            "Segunda-feira",
                            "Terça-feira",
                            "Quarta-feira",
                            "Quinta-feira",
                            "Sexta-feira",
                            "Sábado",
                            "Domingo"
                        ][weekday(self.date) as usize],
                        self.date.day(),
                        MONTHS[self.date.month0() as usize].to_lowercase(),
                        self.date.year()
                    )
                } else {
                    p.name()
                };
                u.label(RichText::new(date_title).size(16.).color(IVORY));
                let mut target = self.date;
                u.with_layout(Layout::right_to_left(Align::Center), |u| {
                    if u.button("Hoje").clicked() {
                        target = today()
                    }
                    picker(u, &mut target, data.week, &mut self.typed, &mut self.error);
                });
                if target != self.date {
                    self.go(self.screen, self.k, target)
                }
            });
        }
        if !self.msg.is_empty() || self.undo || !self.error.is_empty() {
            ui.horizontal_wrapped(|u| {
                if !self.error.is_empty() {
                    u.colored_label(u.visuals().error_fg_color, &self.error);
                    if u.button("Recarregar").clicked() {
                        self.send(Action::Refresh)
                    }
                } else {
                    u.label(&self.msg);
                }
                if self.undo && u.button("Desfazer última alteração").clicked() {
                    self.ask(
                        Action::Undo,
                        "Desfazer a última alteração salva nesta sessão?",
                    )
                }
            });
        }
        ui.add_space(8.);
    }
    fn flexible(&mut self, ui: &mut Ui, data: &Data, p: Period) {
        let entries = data.flexible(p);
        if entries.is_empty() {
            return;
        }
        ui.separator();
        ui.colored_label(GOLD, "Compromissos sem horário");
        for e in entries {
            let s = e.series;
            ui.push_id(("livre", s.id, e.day), |u| {
                u.horizontal_wrapped(|u| {
                    if p.kind != 0 {
                        tip(u, Period::daily(e.day).name());
                    }
                    dot(u, &data.cats[&s.cat]);
                    if e.goal == 1 {
                        let mut checked = e.done > 0;
                        if u.checkbox(&mut checked, &s.title).changed() {
                            self.send(Action::FixedProgress(
                                s.id,
                                e.day,
                                if checked { 1 } else { -1 },
                            ));
                        }
                    } else {
                        u.strong(&s.title);
                        u.colored_label(GOLD, e.progress());
                        for (label, delta, enabled) in
                            [("−1", -1, e.done > 0), ("+1", 1, e.done < e.goal)]
                        {
                            if u.add_enabled(enabled, Button::new(label)).clicked() {
                                self.send(Action::FixedProgress(s.id, e.day, delta));
                            }
                        }
                    }
                    tip(u, data.cat(s.cat));
                });
            });
        }
    }
    fn agenda(&mut self, ui: &mut Ui, data: &Data, p: Period, blocks: &[Block]) {
        let sums = data.totals(p, blocks);
        let total: i32 = sums.values().map(|v| v.0).sum();
        let done: i32 = sums.values().map(|v| v.1).sum();
        if p.kind <= 1 {
            ui.horizontal(|u| {
                let start = week(self.date, data.week);
                let width = (u.available_width() - u.spacing().item_spacing.x * 6.) / 7.;
                for i in 0..7 {
                    let d = day(start, i);
                    let text = format!("{}  {}", DAYS[weekday(d) as usize], d.format("%d"));
                    let mut b = Button::new(RichText::new(&text).color(ASH))
                        .fill(RAIL)
                        .stroke(Stroke::new(1_f32, EDGE));
                    if d == self.date {
                        b = Button::new(RichText::new(&text).color(GOLD).strong())
                            .fill(BRONZE)
                            .stroke(Stroke::new(1_f32, GOLD))
                    } else if d == today() {
                        b = b.stroke(Stroke::new(1.5_f32, GOLD))
                    }
                    if u.add_sized([width, 34.], b).clicked() {
                        self.go(0, 0, d)
                    }
                }
            });
            ui.add_space(5.);
        }
        card(ui, |u| {
            let completed = blocks.iter().filter(|b| b.done()).count();
            u.horizontal(|u| {
                let width = (u.available_width()
                    - 6. * u.spacing().item_spacing.x
                    - 3. * u.spacing().item_spacing.x
                    - 4.)
                    / 4.;
                for (i, (label, n)) in [
                    ("Planejado", total),
                    ("Realizado", done),
                    ("Diferença", done - total),
                    ("Livre", p.cap() - total),
                ]
                .iter()
                .enumerate()
                {
                    if i > 0 {
                        u.add(
                            Separator::default()
                                .vertical()
                                .spacing(u.spacing().item_spacing.x),
                        );
                    }
                    metric(u, label, hm(*n), width, i == 1);
                }
            });
            u.add_space(4.);
            let progress = if total > 0 {
                done as f32 / total as f32
            } else {
                0.
            };
            u.add(
                ProgressBar::new(progress.min(1.))
                    .fill(GOLD)
                    .desired_width(u.available_width())
                    .desired_height(5.),
            );
            u.horizontal_wrapped(|u| {
                u.label(
                    RichText::new(format!("{} do tempo planejado", pct(done, total)))
                        .size(13.)
                        .color(GOLD),
                );
                tip(
                    u,
                    format!("·   Blocos concluídos   {completed} de {}", blocks.len()),
                );
                u.with_layout(Layout::right_to_left(Align::Center), |u| {
                    tip(u, format!("Variação   {}", pct(done - total, total)));
                });
            });
            if self.show_compare {
                u.separator();
                Grid::new("comparar")
                    .striped(true)
                    .spacing([14., 10.])
                    .show(u, |u| {
                        for s in [
                            "Categoria",
                            "Cota",
                            "Planejado",
                            "Realizado",
                            "Diferença",
                            "Variação",
                            "Saldo",
                        ] {
                            u.strong(s);
                        }
                        u.end_row();
                        for (&id, c) in &data.cats {
                            let (a, b) = sums.get(&id).copied().unwrap_or_default();
                            let q = data
                                .plans
                                .get(&p)
                                .and_then(|q| q.get(&id))
                                .copied()
                                .unwrap_or(0);
                            if c.archived && a + b + q == 0 {
                                continue;
                            }
                            u.label(&c.name);
                            for s in [hm(q), hm(a), hm(b), hm(b - a), pct(b - a, a), hm(q - b)] {
                                u.label(s);
                            }
                            u.end_row();
                        }
                    });
            }
        });
        if p.kind == 2 {
            let start = week(p.start, data.week);
            ui.horizontal(|u| {
                let width = (u.available_width() - u.spacing().item_spacing.x * 6.) / 7.;
                for i in 0..7 {
                    u.add_sized(
                        [width, 24.],
                        Label::new(
                            RichText::new(DAYS[((data.week - 1 + i) % 7) as usize]).strong(),
                        ),
                    );
                }
            });
            for row in 0..6 {
                if day(start, row * 7) >= p.end() {
                    break;
                }
                ui.horizontal(|u| {
                    let w = (u.available_width() - u.spacing().item_spacing.x * 6.) / 7.;
                    for col in 0..7 {
                        let d = day(start, row * 7 + col);
                        if !p.contains(d) {
                            u.allocate_space(vec2(w, 70.));
                            continue;
                        }
                        let one = Period::daily(d);
                        let n = blocks.iter().map(|b| b.minutes(one)).sum::<i32>();
                        let real = data
                            .blocks
                            .iter()
                            .map(|b| b.actual_minutes(one))
                            .sum::<i32>();
                        let text = format!(
                            "{}{}\n{}\n{}",
                            d.format("%d"),
                            if d == today() { " · Hoje" } else { "" },
                            hm(n),
                            hm(real)
                        );
                        let mut b = Button::new(text).corner_radius(7.);
                        if d == self.date {
                            b = b.stroke(Stroke::new(2.0_f32, GOLD))
                        }
                        if u.add_sized([w, 70.], b)
                            .on_hover_text("Dia · planejado · realizado")
                            .clicked()
                        {
                            self.go(2, 2, d)
                        }
                    }
                });
            }
            card(ui, |u| {
                u.horizontal(|u| {
                    u.strong(Period::daily(self.date).name());
                    if u.button("Ver dia").clicked() {
                        self.go(0, 0, self.date)
                    }
                });
                let d = self.date;
                for b in blocks.iter().filter(|b| b.minutes(Period::daily(d)) > 0) {
                    u.push_id(b.id, |u| self.block_row(u, data, b, d));
                }
                self.flexible(u, data, Period::daily(d));
            });
            return;
        }
        for n in 0..p.days() {
            let d = day(p.start, n);
            let span = Period::daily(d);
            card(ui, |u| {
                if p.kind == 1 {
                    u.horizontal(|u| {
                        if u.link(span.name()).clicked() {
                            self.go(0, 0, d)
                        }
                        let (a, b) = data.blocks.iter().fold((0, 0), |(a, b), x| {
                            (a + x.minutes(span), b + x.actual_minutes(span))
                        });
                        let fixed: i32 = blocks
                            .iter()
                            .filter(|b| b.id <= 0)
                            .map(|b| b.minutes(span))
                            .sum();
                        u.label(format!(
                            "{} previstos  ·  {} realizados",
                            hm(a + fixed),
                            hm(b)
                        ));
                    });
                }
                if p.kind == 0 {
                    u.horizontal_wrapped(|u| {
                        u.heading("Programação");
                        u.with_layout(Layout::right_to_left(Align::Center), |u| {
                            if u.button("Imprimir o dia").clicked() {
                                self.go(8, 0, d)
                            }
                            if u.button("Checklist").clicked() {
                                self.go(5, 0, d)
                            }
                            if blocks.is_empty()
                                && data.has_categories()
                                && u.button("Definir cotas").clicked()
                            {
                                self.go(4, 0, d)
                            }
                        });
                    });
                    u.add_space(5.);
                }
                let mut empty = true;
                for b in blocks.iter().filter(|x| x.minutes(span) > 0) {
                    empty = false;
                    u.push_id((d, b.id), |u| {
                        self.block_row(u, data, b, d);
                    });
                }
                if empty {
                    tip(
                        u,
                        if data.has_categories() {
                            "Sem horários reservados."
                        } else {
                            "Crie uma categoria para agendar horários. A checklist já aceita tarefas avulsas."
                        },
                    );
                }
                for &(date, t, end) in &data.gaps {
                    if date == d {
                        u.horizontal(|u| {
                            u.label(format!("{} · faixa reservada", range(t, end - t)));
                            if u.button("Liberar").clicked() {
                                self.ask(
                                    Action::Release(d, t),
                                    "Liberar esse espaço para o gerador?",
                                )
                            }
                        });
                    }
                }
                self.flexible(u, data, span);
                let entries = data.checklist(span);
                if !entries.is_empty() {
                    u.separator();
                    let (done, total) = task_totals(&entries);
                    u.horizontal_wrapped(|u| {
                        u.colored_label(GOLD, format!("Tarefas do dia · {done} de {total}"));
                        if u.button("Abrir lista do dia").clicked() {
                            self.go(5, 0, d);
                        }
                    });
                    for e in entries.iter().filter(|e| e.done < e.goal) {
                        u.label(format!("{}   ·   {} de {}", e.task.title, e.done, e.goal));
                    }
                }
                if p.kind == 0 {
                    u.add_space(2.);
                    u.label(caption("Anotações do dia"));
                    let original = data.notes.get(&d).cloned().unwrap_or_default();
                    let text = self
                        .pending
                        .notes
                        .entry(d)
                        .or_insert_with(|| original.clone());
                    u.add(
                        TextEdit::multiline(text)
                            .hint_text("O que você quer lembrar hoje?")
                            .desired_rows(2)
                            .desired_width(f32::INFINITY),
                    );
                    let value = text.clone();
                    if value == original {
                        self.pending.notes.remove(&d);
                    } else if accent(u, "Salvar anotação") {
                        if value.trim().is_empty() {
                            self.ask(Action::Note(d, value), "Apagar esta anotação?")
                        } else {
                            self.send(Action::Note(d, value))
                        }
                    }
                } else if let Some(note) = data.notes.get(&d) {
                    tip(u, note)
                }
            });
        }
    }
    fn block_row(&mut self, u: &mut Ui, data: &Data, b: &Block, d: Day) {
        u.horizontal_wrapped(|u| {
            let mut done = b.done();
            if u.checkbox(&mut done, "")
                .on_hover_text("Alternar conclusão")
                .changed()
            {
                let mut x = b.clone();
                if done {
                    x.inform(b.n);
                    self.send(Action::save(x))
                } else {
                    x.actual.clear();
                    self.ask(
                        Action::save(x),
                        "Reabrir este bloco e remover o tempo realizado?",
                    )
                }
            }
            let start = b.pos(d).max(0);
            u.add_sized(
                [114., 34.],
                Label::new(
                    RichText::new(format!(
                        "{} – {}",
                        clock(start),
                        clock(start + b.minutes(Period::daily(d)))
                    ))
                    .size(15.)
                    .color(IVORY),
                )
                .halign(Align::LEFT),
            );
            dot(u, &data.cats[&b.cat]);
            u.add_sized(
                [92., 32.],
                Label::new(RichText::new(data.cat(b.cat)).color(ASH))
                    .halign(Align::LEFT)
                    .truncate(),
            )
            .on_hover_text(data.cat(b.cat));
            let movable = b.fixed.is_none() && !b.done();
            let label = if b.name.is_empty() {
                "Detalhar"
            } else {
                &b.name
            };
            let r = u
                .add(
                    Label::new(RichText::new(label).size(16.).color(if b.done() {
                        ASH
                    } else {
                        IVORY
                    }))
                    .sense(if movable {
                        Sense::click_and_drag()
                    } else {
                        Sense::click()
                    }),
                )
                .on_hover_text(if movable {
                    "Arraste para ajustar o horário. Um clique abre a edição."
                } else {
                    "Ver detalhes"
                });
            if r.clicked() {
                if b.fixed.is_some() {
                    self.go(6, self.k, d)
                } else {
                    self.form = Some(Form::new(What::Block(b.clone())))
                }
            }
            if movable && r.drag_started() {
                self.drag = Some((b.id, 0))
            }
            if r.dragged() && movable {
                if let Some((_, v)) = &mut self.drag {
                    *v += r.drag_delta().y.round() as i32;
                    u.label(hm(*v / 14 * data.step));
                }
            }
            if r.drag_stopped() {
                if let Some((_, v)) = self.drag.take() {
                    let delta = v / 14 * data.step;
                    if delta != 0 {
                        let mut x = b.clone();
                        x.edited = true;
                        x.d = day(x.d, (x.t + delta).div_euclid(1440));
                        x.t = (x.t + delta).rem_euclid(1440);
                        self.send(Action::save(x))
                    }
                }
            }
            if b.fixed.is_some() {
                tip(u, data.fixed_label(b))
            }
            if b.locked {
                tip(u, "Travado")
            }
            if b.done() {
                tip(
                    u,
                    format!("Feito · {}", hm(b.actual_minutes(Period::daily(d)))),
                )
            }
            if u.available_width() < 84. {
                u.end_row();
            }
            u.with_layout(Layout::right_to_left(Align::Center), |u| {
                u.menu_button("Opções", |u| {
                    let mut click = |s: &str| {
                        let yes = u.button(s).clicked();
                        if yes {
                            u.close_menu()
                        }
                        yes
                    };
                    if b.fixed.is_none() {
                        if click("Editar bloco") {
                            self.form = Some(Form::new(What::Block(b.clone())))
                        }
                        if click(if b.locked { "Destravar" } else { "Travar" }) {
                            let mut x = b.clone();
                            x.locked = !x.locked;
                            self.send(Action::save(x))
                        }
                        if !b.done() && click("Dividir") {
                            self.form = Some(Form::new(What::Split(b.clone())))
                        }
                    } else if click("Compromissos fixos") {
                        self.go(6, self.k, d)
                    }
                    if click("Duplicar") {
                        let mut x = Block::new(
                            b.cat,
                            day(b.d, (b.t + b.n) / 1440),
                            (b.t + b.n) % 1440,
                            b.n,
                        );
                        x.name = b.name.clone();
                        x.note = b.note.clone();
                        self.form = Some(Form::new(What::Block(x)))
                    }
                    if click("Registrar realização") {
                        self.form = Some(Form::new(What::Done(b.clone())))
                    }
                    if !b.protected() && click("Remover") {
                        self.ask(
                            Action::Blocks {
                                delete: vec![b.id],
                                save: vec![],
                                reserve: true,
                                clear: None,
                            },
                            "Remover o bloco e reservar este espaço livre na regeneração?",
                        )
                    }
                });
            });
        });
        if !b.note.is_empty() {
            tip(u, &b.note)
        }
        u.separator();
    }

    fn categories(&mut self, u: &mut Ui, data: &Data) {
        if !data.has_categories() {
            card(u, |u| {
                u.heading("Crie suas categorias");
                tip(u,"Use Nova categoria para escolher um nome e uma cor. Você pode editar tudo depois.");
            });
        }
        for c in data.cats.values().filter(|c| !c.archived) {
            self.category_card(u, data, c);
        }
        let count = data.cats.values().filter(|c| c.archived).count();
        if count > 0 {
            u.collapsing(format!("Arquivadas ({count})"),|u|{
                tip(u,"Os registros vinculados foram preservados. Você pode reativar a categoria ou transferir os vínculos.");
                for c in data.cats.values().filter(|c|c.archived) {
                    self.category_card(u,data,c);
                }
            });
        }
    }
    fn category_card(&mut self, u: &mut Ui, data: &Data, c: &Cat) {
        card(u, |u| {
            u.horizontal_wrapped(|u| {
                dot(u, c);
                u.strong(&c.name);
                if c.archived {
                    tip(u, "Arquivada")
                }
                if u.button("Editar").clicked() {
                    self.form = Some(Form::new(What::Cat(c.clone())))
                }
                if u.button(if c.archived { "Reativar" } else { "Arquivar" })
                    .clicked()
                {
                    let mut x = c.clone();
                    x.archived = !x.archived;
                    self.send(Action::Category(x))
                }
                if data
                    .cats
                    .values()
                    .any(|target| !target.archived && target.id != c.id)
                    && u.button("Transferir vínculos").clicked()
                {
                    self.form = Some(Form::new(What::Transfer(c.id)))
                }
                if u.button("Excluir").clicked() {
                    self.ask(
                        Action::RemoveCat(c.id, None),
                        "Excluir a categoria? Se houver vínculos, use Transferir ou Arquivar.",
                    )
                }
            });
            let links = [
                data.blocks.iter().filter(|b| b.cat == c.id).count(),
                data.plans
                    .values()
                    .filter(|q| q.contains_key(&c.id))
                    .count(),
                data.series.iter().filter(|s| s.cat == c.id).count(),
                data.tasks.iter().filter(|t| t.cat == c.id).count(),
            ];
            if links.iter().sum::<usize>() > 0 {
                tip(
                    u,
                    format!(
                        "{} blocos  ·  {} cotas  ·  {} compromissos  ·  {} tarefas",
                        links[0], links[1], links[2], links[3]
                    ),
                )
            }
            let window = match (c.from, c.to) {
                (Some(a), Some(b)) => format!("{} – {}", clock(a), clock(b)),
                _ => "Sem preferência".into(),
            };
            tip(
                u,
                format!(
                    "{}   ·   {}   ·   mínimo {}   ·   máximo {}",
                    c.color,
                    window,
                    c.min.map(hm).unwrap_or("livre".into()),
                    c.max.map(hm).unwrap_or("livre".into())
                ),
            );
        });
    }
    fn plan(&mut self, u: &mut Ui, data: &Data, p: Period, blocks: &[Block]) {
        let saved = data.plans.get(&p).cloned().unwrap_or_default();
        if !data.has_categories() {
            self.create_category_prompt(u);
            if saved.is_empty() {
                return;
            }
        }
        let sums = data.totals(p, blocks);
        let mut edits = self.pending.edits.remove(&p).unwrap_or_default();
        let original = data.options(p);
        let mut opts = self
            .pending
            .options
            .remove(&p)
            .unwrap_or_else(|| original.clone());
        let mut values = Quotas::new();
        let mut valid = true;
        let mut save = false;
        let mut copy = false;
        let mut delete = false;
        card(u, |u| {
            u.heading("Metas de tempo");
            tip(
                u,
                "Marque Agendar para reservar horários. As demais metas ficam como referência.",
            );
            if p.kind == 0 {
                let mut off = opts.off.contains(&0);
                if u.checkbox(&mut off, "Dia sem cotas · manter só fixos e tarefas")
                    .changed()
                {
                    if off {
                        opts.off.insert(0);
                    } else {
                        opts.off.remove(&0);
                    }
                }
            } else if p.kind == 1 {
                u.label("Distribuir as horas nos dias marcados");
                u.horizontal_wrapped(|u| {
                    for i in 0..7 {
                        let d = day(p.start, i);
                        let selected = !opts.off.contains(&i);
                        if u.selectable_label(
                            selected,
                            format!("{} {}", DAYS[weekday(d) as usize], d.format("%d")),
                        )
                        .clicked()
                        {
                            if selected {
                                opts.off.insert(i);
                            } else {
                                opts.off.remove(&i);
                            }
                        }
                    }
                });
            } else {
                tip(
                    u,
                    format!(
                        "{} dias disponíveis. Ajuste as folgas na visão semanal.",
                        opts.active(p)
                    ),
                );
            }
            u.add_space(6.);
            let top = u.available_rect_before_wrap();
            u.add_space(63.);
            let table_width = (u.available_width() - 80.) / 6.;
            Grid::new("cotas")
                .min_col_width(table_width.max(60.))
                .striped(true)
                .spacing([14., 12.])
                .show(u, |u| {
                    for s in [
                        "Categoria",
                        "Min ou h:mm",
                        "Agendar",
                        if p.kind == 0 {
                            "Meta"
                        } else {
                            "Média por dia"
                        },
                        "Realizado",
                        "Saldo",
                    ] {
                        u.strong(s);
                    }
                    u.end_row();
                    for (&id, c) in &data.cats {
                        if c.archived && !saved.contains_key(&id) && !edits.contains_key(&id) {
                            continue;
                        }
                        let text = edits
                            .entry(id)
                            .or_insert_with(|| saved.get(&id).copied().unwrap_or(0).to_string());
                        u.horizontal(|u| {
                            dot(u, c);
                            u.label(&c.name);
                        });
                        u.add(TextEdit::singleline(text).desired_width(85.));
                        let value = if text.is_empty() {
                            Some(0)
                        } else {
                            number(text).ok()
                        };
                        let n = value.unwrap_or(0);
                        let real = sums.get(&id).map_or(0, |v| v.1);
                        let mut scheduled = opts.schedule.contains(&id);
                        if u.checkbox(&mut scheduled, "")
                            .on_hover_text("Incluir esta meta ao gerar o cronograma")
                            .changed()
                        {
                            if scheduled {
                                opts.schedule.insert(id);
                            } else {
                                opts.schedule.remove(&id);
                            }
                        }
                        if value.is_none() || n > p.cap() {
                            valid = false;
                            u.colored_label(
                                u.visuals().error_fg_color,
                                if value.is_none() {
                                    "Inválido"
                                } else {
                                    "Excede o período"
                                },
                            );
                        } else if opts.active(p) == 0 {
                            tip(u, "Sem cotas");
                        } else {
                            u.label(opts.daily_hint(p, n));
                        }
                        u.label(hm(real));
                        u.label(hm(n - real));
                        u.end_row();
                        if n > 0 || saved.contains_key(&id) {
                            values.insert(id, n);
                        }
                    }
                });
            let total = opts.scheduled(&values).min(i64::from(i32::MAX)) as i32;
            let free = p.cap() - total;
            let color = if free < 0 {
                u.visuals().error_fg_color
            } else {
                u.visuals().strong_text_color()
            };
            u.painter().text(
                top.min,
                Align2::LEFT_TOP,
                if free < 0 {
                    format!("Excesso de {} nas metas a agendar", hm(-free))
                } else if opts.active(p) == 0 {
                    "Sem cotas nos dias selecionados".into()
                } else {
                    format!(
                        "Para agendar {}    ·    {} de referência    ·    {} no período",
                        hm(total),
                        hm(values
                            .iter()
                            .filter(|(id, _)| !opts.schedule.contains(id))
                            .fold(0i32, |sum, (_, n)| sum.saturating_add(*n))),
                        hm(p.cap())
                    )
                },
                FontId::proportional(17.),
                color,
            );
            let rect = Rect::from_min_size(top.min + vec2(0., 30.), vec2(top.width(), 15.));
            u.painter()
                .rect_filled(rect, 4., u.visuals().faint_bg_color);
            let mut left = rect.left();
            for (&id, &n) in &values {
                if !opts.schedule.contains(&id) || opts.active(p) == 0 {
                    continue;
                }
                let len = rect.width() * n as f32 / p.cap().max(total) as f32;
                u.painter().rect_filled(
                    Rect::from_min_size(pos2(left, rect.top()), vec2(len, rect.height())),
                    2.,
                    crate::edit::color(&data.cats[&id].color),
                );
                left += len;
            }
            u.separator();
            tip(u, "Digite 12:00 para 12 horas ou 90 para 90 minutos.");
            if opts.active(p) > 0 && total > opts.active(p) * 1440 {
                u.colored_label(
                    u.visuals().warn_fg_color,
                    "As horas marcadas não cabem nos dias selecionados. Revise a simulação.",
                );
            }
            u.horizontal_wrapped(|u| {
                u.add_enabled_ui(valid && free >= 0, |u| save = accent(u, "Salvar cotas"));
                if u.button("Gerar cronograma").clicked() {
                    self.go(7, self.k, self.date)
                }
            });
            u.horizontal_wrapped(|u| {
                u.label("Copiar de");
                u.add(TextEdit::singleline(&mut self.source).desired_width(110.));
                copy = u.button("Copiar para edição").clicked();
                if data.plans.contains_key(&p) {
                    u.with_layout(Layout::right_to_left(Align::Center), |u| {
                        delete = u
                            .button(RichText::new("Excluir organograma").color(RED))
                            .clicked();
                    });
                }
            });
            tip(u,"Salve antes de gerar. As folgas valem para a mesma data no dia, na semana e no mês.");
        });
        let changed = values != saved || !valid || opts != original;
        if copy {
            match parse_day(&self.source).and_then(|d| {
                let source = Period::new(p.kind, d, data.week);
                data.plans
                    .get(&source)
                    .map(|q| (q, data.options(source)))
                    .context("Não há organograma salvo na origem.")
            }) {
                Ok((q, mut copied_opts)) => {
                    if p.kind == 2 {
                        copied_opts.off = original.off.clone();
                    }
                    let copied: Map<_, _> = edits
                        .keys()
                        .map(|&id| (id, q.get(&id).unwrap_or(&0).to_string()))
                        .collect();
                    if changed && (copied != edits || copied_opts != opts) {
                        self.confirm = Some((Confirmation::Copy(p, copied,copied_opts),
                            "Substituir as cotas em edição deste período pela cópia? As cotas salvas serão mantidas até você salvar.".into()));
                    } else {
                        edits = copied;
                        opts = copied_opts;
                    }
                    self.pending.edits.insert(p, edits);
                    self.pending.options.insert(p, opts);
                }
                Err(e) => {
                    self.error = e.to_string();
                    if changed {
                        self.pending.edits.insert(p, edits);
                        self.pending.options.insert(p, opts);
                    }
                }
            }
            return;
        }
        if changed {
            self.pending.edits.insert(p, edits);
            self.pending.options.insert(p, opts.clone());
        }
        if delete {
            self.ask(
                Action::Plan(p, None),
                "Excluir as cotas deste período? A agenda e a checklist serão preservadas.",
            );
        }
        if save {
            values.retain(|_, m| *m > 0);
            let action = Action::Schedule(p, values, opts);
            if data.plans.contains_key(&p) {
                self.ask(
                    action,
                    "Substituir as metas e atualizar os dias selecionados? A agenda só muda ao aplicar uma simulação.",
                )
            } else {
                self.send(action)
            }
        }
    }
    fn checklist(&mut self, u: &mut Ui, data: &Data, p: Period) {
        self.flexible(u, data, p);
        let tasks = data.checklist(p);
        let plan = data.plans.get(&p);
        let (completed, total) = task_totals(&tasks);
        u.horizontal_wrapped(|u| {
            u.label(
                RichText::new(format!(
                    "Tarefas · execuções concluídas   {completed} de {total}"
                ))
                .color(IVORY)
                .size(16.),
            );
            if !tasks.is_empty() {
                u.add(
                    ProgressBar::new(completed as f32 / total as f32)
                        .fill(GOLD)
                        .desired_width(140.)
                        .desired_height(5.),
                );
            }
        });
        tip(
            u,
            if plan.is_some() {
                "As tarefas detalham as cotas sem reservar novos horários."
            } else {
                "Ainda não há cotas salvas. Você já pode adicionar tarefas."
            },
        );
        for id in std::iter::once(0).chain(data.cats.keys().copied()) {
            let q = plan.and_then(|v| v.get(&id));
            let group: Vec<_> = tasks.iter().copied().filter(|e| e.task.cat == id).collect();
            if id > 0 && data.cats[&id].archived && group.is_empty() && q.is_none() {
                continue;
            }
            let assigned = group
                .iter()
                .map(Tick::minutes)
                .sum::<i64>()
                .min(i32::MAX as i64) as i32;
            card(u, |u| {
                u.horizontal_wrapped(|u| {
                    if id > 0 {
                        dot(u, &data.cats[&id])
                    }
                    u.label(RichText::new(data.cat(id)).font(serif(18.)).color(IVORY));
                    let text = format!(
                        "Tarefas {}   /   {}",
                        hm(assigned),
                        q.map(|&v| format!("Cota {}", hm(v)))
                            .unwrap_or("Sem cota".into())
                    );
                    if q.is_some_and(|v| assigned > *v) {
                        u.colored_label(u.visuals().warn_fg_color, text);
                    } else {
                        tip(u, text)
                    }
                    u.with_layout(Layout::right_to_left(Align::Center), |u| {
                        if u.button("+  Nova tarefa").clicked() {
                            self.form = Some(Form::task(p, id))
                        }
                    });
                });
                for e in group {
                    let t = e.task;
                    u.push_id((t.id, e.day), |u| {
                        u.separator();
                        u.horizontal_wrapped(|u| {
                            if p.kind != 0 {
                                tip(
                                    u,
                                    e.day
                                        .map(|d| Period::daily(d).name())
                                        .unwrap_or("Sem data".into()),
                                )
                            }
                            let title = format!("{} {}", ICONS[t.icon].1, t.title);
                            if let (Some(_), Some(d)) = (&t.rule, e.day) {
                                u.strong(title);
                                u.colored_label(GOLD, e.progress());
                                if u.add_enabled(e.done > 0, Button::new("−1"))
                                    .on_hover_text("Desfazer uma execução")
                                    .clicked()
                                {
                                    self.send(Action::Progress(t.id, d, -1))
                                }
                                if u.add_enabled(e.done < e.goal, Button::new("+1"))
                                    .on_hover_text("Registrar uma execução")
                                    .clicked()
                                {
                                    self.send(Action::Progress(t.id, d, 1))
                                }
                            } else {
                                let mut checked = t.done;
                                if u.checkbox(&mut checked, title).changed() {
                                    let mut x = t.clone();
                                    x.done = checked;
                                    self.send(Action::Task(x))
                                }
                            }
                            if let Some(n) = t.minutes {
                                u.label(if e.goal > 1 {
                                    format!("{} por vez", hm(n))
                                } else {
                                    hm(n)
                                });
                            }
                            if u.button("Editar").clicked() {
                                self.form = Some(Form::new(What::Task(t.clone())))
                            }
                            if u.button("Excluir").clicked() {
                                self.ask(
                                    Action::DeleteTask(t.id),
                                    if t.rule.is_some() {
                                        "Excluir a série inteira e seu progresso em todas as datas?"
                                    } else {
                                        "Excluir esta tarefa?"
                                    },
                                )
                            }
                        });
                        if let Some(r) = &t.rule {
                            tip(u, r.calendar.description(r.goal));
                        }
                        if !t.note.is_empty() {
                            tip(u, &t.note)
                        }
                    });
                }
            });
        }
        if p.kind == 0
            && tasks.iter().any(|e| e.task.rule.is_some() || e.task.p == p)
            && u.button(RichText::new("Apagar checklist do dia").color(RED))
                .clicked()
        {
            self.ask(Action::Clear(p),"Excluir tarefas deste dia e omitir as repetições nesta data? As outras datas e as listas semanais e mensais serão mantidas.")
        }
    }
    fn fixed(&mut self, u: &mut Ui, data: &Data) {
        if !data.has_categories() {
            tip(
                u,
                "Crie uma categoria para organizar os compromissos fixos.",
            );
        } else if data.series.is_empty() {
            tip(
                u,
                "Escolha os dias e a frequência. Use Sem horário para fazer o compromisso ao longo do dia.",
            )
        }
        for s in data.series.iter().rev() {
            card(u, |u| {
                u.horizontal_wrapped(|u| {
                    dot(u, &data.cats[&s.cat]);
                    u.strong(&s.title);
                    u.label(data.cat(s.cat));
                    u.label(s.hours_label());
                    if s.end.is_some_and(|e| e < today()) {
                        tip(u, "Encerrado")
                    } else {
                        if u.button("Editar").clicked() {
                            self.form = Some(Form::new(What::Series(s.clone())))
                        }
                        if u.button(if s.start < today() {
                            "Encerrar"
                        } else {
                            "Excluir"
                        })
                        .clicked()
                        {
                            self.ask(
                                Action::Stop(s.clone()),
                                "Remover as ocorrências a partir de hoje, mantendo o histórico?",
                            )
                        }
                    }
                });
                u.label(s.summary());
                tip(
                    u,
                    format!(
                        "{} – {}   ·   {} exceções",
                        date(s.start),
                        s.end.map(date).unwrap_or("Sem fim".into()),
                        s.exceptions.len()
                    ),
                );
                let dates = s
                    .upcoming(today())
                    .into_iter()
                    .map(date)
                    .collect::<Vec<_>>();
                if !dates.is_empty() {
                    u.label(format!("Próximas datas   {}", dates.join("   ·   ")));
                }
            });
        }
    }
    fn create_category_prompt(&mut self, u: &mut Ui) {
        card(u, |u| {
            u.heading("Comece pelas categorias");
            tip(
                u,
                "Escolha suas categorias para distribuir as horas e gerar o cronograma.",
            );
            if accent(u, "+  Criar categoria") {
                self.form = Some(Form::new_category())
            }
        });
    }
    fn simulate(&mut self, u: &mut Ui, data: &Data, p: Period) {
        card(u, |u| {
            u.heading("O que entra no cronograma?");
            tip(
                u,
                "Fixos e tarefas sempre aparecem. As tarefas ficam na lista, sem ocupar horários.",
            );
            if self.pending.edits.contains_key(&p) {
                u.colored_label(
                    u.visuals().warn_fg_color,
                    "Há alterações não salvas. A simulação usa as metas salvas.",
                );
            }
            u.horizontal_wrapped(|u| {
                let only = accent(u, "Só fixos e tarefas");
                let with_goals = u.button("Incluir metas marcadas").clicked();
                if only || with_goals {
                    self.error.clear();
                    if only {
                        self.zero = false;
                    }
                    self.proposal = None;
                    match generate_mode(data, p, self.zero, only) {
                        Ok(v) => self.proposal = Some(v),
                        Err(e) => self.error = e.to_string(),
                    }
                }
            });
            u.horizontal_wrapped(|u| {
                if u.radio_value(&mut self.zero, false, "Regenerar preservando edições")
                    .changed()
                    || u.radio_value(&mut self.zero, true, "Gerar do zero")
                        .changed()
                {
                    self.proposal = None;
                }
            });
            tip(u,"Gerar do zero só se aplica ao incluir metas. Substitui também ajustes, travas e reservas após confirmação.");
        });
        if let Some(v) = &self.proposal {
            let mut apply = false;
            card(u, |u| {
                u.heading(format!(
                    "{} blocos   ·   {} disponíveis",
                    v.blocks.len(),
                    hm(v.free)
                ));
                for text in &v.warnings {
                    u.label(text);
                }
                for (&id, c) in &data.cats {
                    let planned: i32 = v
                        .blocks
                        .iter()
                        .filter(|b| b.cat == id)
                        .map(|b| b.minutes(p))
                        .sum();
                    let n = v.quota.get(&id).copied().unwrap_or(0);
                    if n > 0 {
                        u.label(format!(
                            "{}   ·   cota {}   ·   planejado {}   ·   saldo {}",
                            c.name,
                            hm(n),
                            hm(planned),
                            hm(n - planned)
                        ));
                    }
                }
                let loose = without_time(data, p);
                if !loose.is_empty() {
                    u.strong("Ao longo do dia");
                    for item in loose {
                        u.label(item);
                    }
                }
                apply = accent(u, "Aplicar ao cronograma");
                u.collapsing("Revisar horários", |u| {
                    for b in &v.blocks {
                        u.label(format!(
                            "{}   {}   {}   {}",
                            date(b.d),
                            range(b.t, b.n),
                            data.cat(b.cat),
                            b.name
                        ));
                    }
                });
            });
            if apply {
                self.ask(v.action.clone(), &v.confirmation())
            }
        }
    }

    fn dirty_paper(&self) -> bool {
        if self.screen != 8 || self.k != 0 {
            return false;
        }
        if let (Some(lines), Some(data)) = (&self.draft, &self.data) {
            let p = Period::daily(self.date);
            return *lines != paper::draft(data, p, &data.projected(p));
        }
        false
    }
    fn keep_draft(&mut self) {
        if self.dirty_paper() {
            self.drafts.insert(self.date, self.draft.take().unwrap());
        }
    }
    fn printing(&mut self, u: &mut Ui, data: &Data, p: Period, blocks: &[Block]) {
        if self.draft.is_none() {
            self.draft = Some(if p.kind == 0 {
                self.drafts
                    .remove(&self.date)
                    .unwrap_or_else(|| paper::draft(data, p, blocks))
            } else {
                vec![]
            })
        }
        let lines = self.draft.as_mut().unwrap();
        let mut apply = false;
        if p.kind == 0 {
            tip(
                u,
                "Rascunho de impressão. A ordem e os nomes das categorias alteram apenas o papel.",
            );
            u.collapsing("Revisar horários e textos", |u| {
                let mut cmd = None;
                let count = lines.len();
                for (i, l) in lines.iter_mut().enumerate() {
                    u.push_id(i, |u| {
                        u.horizontal_wrapped(|u| {
                            u.add_enabled_ui(l.b.fixed.is_none(), |u| {
                                u.add(TextEdit::singleline(&mut l.from).desired_width(53.));
                                u.add(TextEdit::singleline(&mut l.to).desired_width(53.));
                            });
                            u.add(TextEdit::singleline(&mut l.cat).desired_width(108.));
                            u.add(TextEdit::singleline(&mut l.title).desired_width(154.));
                            if i > 0 && u.button("↑").clicked() {
                                cmd = Some((i, i - 1))
                            }
                            if i + 1 < count && u.button("↓").clicked() {
                                cmd = Some((i, i + 1))
                            }
                            if l.b.fixed.is_none() {
                                if u.button("Omitir").clicked() {
                                    cmd = Some((i, i))
                                }
                            } else {
                                tip(u, "Fixo")
                            }
                        });
                    });
                }
                if let Some((a, b)) = cmd {
                    if a == b {
                        lines.remove(a);
                    } else {
                        lines.swap(a, b)
                    }
                }
                u.horizontal(|u| {
                    if u.button("Restaurar rascunho").clicked() {
                        *lines = paper::draft(data, p, blocks)
                    }
                    apply = u.button("Aplicar ao cronograma").clicked()
                });
            });
        } else {
            tip(u,"Para ajustar um bloco, escolha o dia correspondente. Os compromissos fixos seguem a série.")
        }
        if apply {
            match paper::changes(data, p, blocks, lines) {
                Ok(action) => {
                    self.ask(
                        action,
                        "Gravar títulos, horários e remoções permitidas na agenda?",
                    );
                    return;
                }
                Err(e) => self.error = e.to_string(),
            }
        }
        let pages = match paper::layout(data, p, blocks, lines) {
            Ok(v) => v,
            Err(e) => {
                u.colored_label(u.visuals().error_fg_color, e.to_string());
                return;
            }
        };
        self.page = self.page.min(pages.len() - 1);
        u.horizontal_wrapped(|u| {
            if accent(u, "Salvar PDF") {
                if let Some(path) =
                    native::choose(&format!("Rotina-{}-{}.pdf", TYPES[p.kind], p.start), "pdf")
                {
                    match paper::save(&path, &pages) {
                        Ok(()) => self.msg = format!("PDF salvo em {}", path.display()),
                        Err(e) => self.error = e.to_string(),
                    }
                }
            }
            if u.button("Imprimir").clicked() {
                match native::print(&pages) {
                    Err(e) => self.error = e.to_string(),
                    Ok(true) => self.msg = "Enviado para impressão.".into(),
                    _ => (),
                }
            }
            if u.button("Anterior").clicked() {
                self.page = self.page.saturating_sub(1)
            }
            u.label(format!("{} / {}", self.page + 1, pages.len()));
            if u.button("Próxima").clicked() {
                self.page = (self.page + 1).min(pages.len() - 1)
            }
            u.add(Slider::new(&mut self.zoom, 0.65..=1.6).text("Zoom"));
        });
        u.add_space(7.);
        let z = self.zoom * (u.available_width() / 600.).min(1.25);
        let size = vec2(595.276 * z, 841.89 * z);
        let (rect, _) = u.allocate_exact_size(size, Sense::hover());
        let painter = u.painter_at(rect);
        painter.rect_filled(rect, 2., Color32::WHITE);
        let xy = |x: f32, y: f32| rect.min + vec2(x * z, y * z);
        for v in paper::primitives(&pages[self.page]) {
            match v {
                Item::Text(x, y, sz, s) => {
                    painter.text(
                        xy(x, y + 2.),
                        Align2::LEFT_BOTTOM,
                        s,
                        FontId::monospace(sz * z),
                        Color32::BLACK,
                    );
                }
                Item::Rule(a, b, c, d) => {
                    painter.line_segment(
                        [xy(a, b), xy(c, d)],
                        Stroke::new((0.7 * z).max(0.65), Color32::BLACK),
                    );
                }
                _ => (),
            }
        }
    }
    fn settings(&mut self, u: &mut Ui) {
        card(u, |u| {
            u.heading("Calendário");
            u.horizontal_wrapped(|u| {
                u.label("Intervalo");
                select(
                    u,
                    "passo",
                    &mut self.step,
                    &["5 min", "10 min", "15 min", "30 min"],
                );
                u.label("Semana começa em");
                select(u, "semana", &mut self.week, &DAYS);
            });
            tip(u,"Alterar a semana não redistribui o histórico. Para consultar as listas antigas, use o início de semana original.");
            if accent(u, "Salvar ajustes") {
                self.ask(
                    Action::Settings([5, 10, 15, 30][self.step], self.week as i32 + 1),
                    "Salvar os ajustes de calendário? As datas gravadas serão mantidas.",
                )
            }
        });
        card(u, |u| {
            u.heading("Backup manual");
            u.label("O arquivo .db contém toda a agenda local, inclusive suas anotações. Guarde-o em um local privado.");
            u.horizontal_wrapped(|u| {
                if accent(u, "Salvar cópia") {
                    if let Some(path) = native::choose(&format!("Rotina-{}.db", today()), "db") {
                        self.send(Action::Export(path))
                    }
                }
                if u.button("Restaurar de um arquivo").clicked() {
                    if let Some(path) = native::choose("", "db") {
                        self.send(Action::Preview(path))
                    }
                }
            });
        });
        card(u, |u| {
            u.heading("Aparência e atalhos");
            u.label("Use Ctrl + ou Ctrl − para ajustar o tamanho do texto e dos controles.");
            u.label(
                "Ctrl+N   Novo bloco     Ctrl+T   Hoje     Ctrl+G   Gerar     Ctrl+P   Impressão",
            );
            tip(
                u,
                "O Rotina funciona offline. Cada computador guarda a própria agenda.",
            );
        });
    }
    fn modals(&mut self, ctx: &Context) {
        if self.ask_close {
            Modal::new(egui_id("encerrar")).show(ctx, |ui| {
                ui.heading("Descartar alterações ainda não salvas?");
                ui.horizontal(|u| {
                    if u.button("Continuar editando").clicked() {
                        self.ask_close = false
                    }
                    if u.button("Sair").clicked() {
                        self.leaving = true;
                        ctx.send_viewport_cmd(ViewportCommand::Close)
                    }
                });
            });
            return;
        }
        if let Some((a, msg)) = self.confirm.clone() {
            let m = Modal::new(egui_id("confirma")).show(ctx, |ui| {
                ui.set_max_width(420.);
                ui.heading("Confirmar alteração");
                ui.label(msg);
                ui.horizontal(|u| {
                    if u.button("Cancelar").clicked() {
                        self.confirm = None
                    }
                    if accent(u, "Confirmar") {
                        self.confirm = None;
                        match a {
                            Confirmation::Save(action) => self.dispatch(action),
                            Confirmation::Copy(period, fields, opts) => {
                                self.pending.edits.insert(period, fields);
                                self.pending.options.insert(period, opts);
                            }
                        }
                    }
                });
            });
            if m.should_close() {
                self.confirm = None
            }
            return;
        }
        if let Some(f) = &mut self.form {
            let mut save = None;
            let mut close = false;
            let modal = Modal::new(egui_id("formulario"))
                .frame(Frame::window(&ctx.style()).inner_margin(19))
                .show(ctx, |ui| {
                    ui.set_min_width(426.);
                    ui.set_max_width(465.);
                    ui.heading(f.title());
                    ui.separator();
                    ScrollArea::vertical()
                        .max_height((ctx.screen_rect().height() - 215.).max(145.))
                        .auto_shrink([false, true])
                        .scroll_bar_visibility(scroll_area::ScrollBarVisibility::AlwaysVisible)
                        .show(ui, |u| {
                            u.add_enabled_ui(!self.busy, |u| {
                                f.display(u, self.data.as_ref().unwrap())
                            });
                        });
                    let error = if !self.error.is_empty() {
                        &self.error
                    } else {
                        &f.err
                    };
                    if !error.is_empty() {
                        ui.colored_label(RED, error);
                    }
                    ui.separator();
                    ui.with_layout(Layout::right_to_left(Align::Center), |u| {
                        if self.busy {
                            u.spinner();
                            return;
                        }
                        if accent(u, "Salvar") {
                            match f.make(self.data.as_ref().unwrap()) {
                                Ok(result) => {
                                    f.err.clear();
                                    save = Some(result);
                                }
                                Err(e) => {
                                    self.error.clear();
                                    f.err = e.to_string();
                                }
                            }
                        }
                        close = u.button("Cancelar").clicked();
                    });
                });
            if !self.busy && (close || modal.should_close()) {
                self.form = None;
                self.error.clear()
            } else if let Some((a, confirm)) = save {
                if let Some(text) = confirm {
                    self.ask(a, &text)
                } else {
                    self.send(a)
                }
            }
        }
    }
}
fn egui_id(key: &str) -> eframe::egui::Id {
    eframe::egui::Id::new(key)
}
impl eframe::App for App {
    fn update(&mut self, ctx: &Context, _: &mut eframe::Frame) {
        self.receive();
        let bg = BLACK;
        if ctx.input(|i| i.viewport().close_requested())
            && !self.leaving
            && (self.form.is_some()
                || !self.pending.notes.is_empty()
                || !self.pending.edits.is_empty()
                || self.dirty_paper()
                || !self.drafts.is_empty()
                || self.busy)
        {
            ctx.send_viewport_cmd(ViewportCommand::CancelClose);
            self.ask_close = true;
        }
        let Some(data) = self.data.clone() else {
            CentralPanel::default().show(ctx, |u| {
                if self.busy {
                    u.spinner();
                    u.label("Abrindo agenda…");
                } else {
                    u.label(&self.error);
                }
            });
            return;
        };
        if self.form.is_none() && self.confirm.is_none() && !self.busy && !self.ask_close {
            for (k, n) in [(Key::N, 10), (Key::T, 0), (Key::G, 7), (Key::P, 8)] {
                if ctx.input_mut(|i| i.consume_key(Modifiers::CTRL, k)) {
                    match n {
                        10 if !data.has_categories() => self.form = Some(Form::new_category()),
                        10 => self.form = Some(Form::block(&data, self.date)),
                        0 => self.go(0, 0, today()),
                        _ => self.go(n, self.k, self.date),
                    }
                }
            }
        }
        self.nav(ctx);
        CentralPanel::default()
            .frame(Frame::new().fill(bg).inner_margin(24))
            .show(ctx, |ui| {
                if self.busy {
                    ui.disable();
                }
                let p = Period::new(self.k, self.date, data.week);
                let prev = (self.screen, self.k, self.date);
                self.heading(ui, &data, p);
                if prev != (self.screen, self.k, self.date) {
                    ctx.request_repaint();
                    return;
                }
                let blocks = data.projected(p);
                ScrollArea::both()
                    .id_salt((self.screen, p.start, p.kind))
                    .auto_shrink([false, false])
                    .show(ui, |u| {
                        u.set_min_width(u.available_width().max(578.));
                        match self.screen {
                            0..=2 => self.agenda(u, &data, p, &blocks),
                            3 => self.categories(u, &data),
                            4 => self.plan(u, &data, p, &blocks),
                            5 => self.checklist(u, &data, p),
                            6 => self.fixed(u, &data),
                            7 => self.simulate(u, &data, p),
                            8 => self.printing(u, &data, p, &blocks),
                            _ => self.settings(u),
                        }
                    });
            });
        self.modals(ctx);
        if self.test.is_some() {
            self.visual(ctx, &data)
        }
    }
}

impl App {
    fn visual(&mut self, ctx: &Context, data: &Data) {
        let (dir, i, n) = self.test.clone().unwrap();
        if n == 0 {
            self.go(i.min(9), if i == 8 { 1 } else { 0 }, today());
            self.show_compare = i == 1;
            if i == 7 {
                self.proposal = generate(data, Period::daily(today()), false).ok()
            }
            if i == 10 {
                self.go(6, 0, today());
                self.form = Some(Form::new(What::Series(data.series[0].clone())))
            }
            if i == 11 {
                self.go(8, 0, today());
            }
        }
        if n == 3 {
            ctx.send_viewport_cmd(ViewportCommand::Screenshot(Default::default()))
        }
        let shot = ctx.input(|x| {
            x.events.iter().find_map(|e| {
                if let Event::Screenshot { image, .. } = e {
                    Some(image.clone())
                } else {
                    None
                }
            })
        });
        if let Some(im) = shot {
            let f = std::fs::File::create(dir.join(format!("Tela-{i:02}.png"))).unwrap();
            let mut img = png::Encoder::new(f, im.size[0] as u32, im.size[1] as u32);
            img.set_color(png::ColorType::Rgba);
            let pixels = im
                .pixels
                .iter()
                .flat_map(|v| v.to_array())
                .collect::<Vec<_>>();
            img.write_header()
                .unwrap()
                .write_image_data(&pixels)
                .unwrap();
            self.form = None;
            if i == 11 {
                self.leaving = true;
                self.test = None;
                ctx.send_viewport_cmd(ViewportCommand::Close)
            } else {
                self.test = Some((dir, i + 1, 0))
            }
        } else {
            self.test = Some((dir, i, n + 1))
        }
        ctx.request_repaint();
    }
}
