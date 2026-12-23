//! Controles declarativos. O adaptador Android só converte estes dados em Views.
use crate::form::{Form, What};
use crate::model::*;
use serde_json::{json, Value};

#[derive(Default)]
pub struct Ui(pub Vec<Value>);
impl Ui {
    pub fn head(&mut self, label: impl ToString) {
        self.0.push(json!(["head", label.to_string()]))
    }
    pub fn text(&mut self, label: impl ToString) {
        self.0.push(json!(["text", label.to_string()]))
    }
    pub fn card(&mut self, title: impl ToString, body: impl ToString, color: &str) {
        self.0
            .push(json!(["card", title.to_string(), body.to_string(), color]))
    }
    pub fn row(&mut self, buttons: &[(&str, &str)]) {
        self.0.push(json!(["row", buttons]))
    }
    pub fn button(&mut self, label: &str, key: &str) {
        self.row(&[(label, key)])
    }
    pub fn primary(&mut self, label: &str, key: &str) {
        self.0.push(json!(["primary", label, key]))
    }
    pub fn input(&mut self, key: &str, label: &str, value: impl ToString, kind: &str) {
        self.0
            .push(json!(["input", key, label, value.to_string(), kind]))
    }
    pub fn check(&mut self, key: &str, label: &str, value: bool) {
        self.0.push(json!(["check", key, label, value]))
    }
    pub fn select(&mut self, key: &str, label: &str, items: &[&str], idx: usize) {
        self.0.push(json!(["select", key, label, items, idx]))
    }
    pub fn bar(&mut self, n: i32, max: i32, color: &str) {
        self.0.push(json!(["bar", n, max, color]))
    }
    fn weekly(&mut self, f: &Form) {
        self.0.push(json!(["weekly"]));
        self.head("Dias da semana");
        self.text("Escolha quantos dias por semana e ajuste a seleção abaixo.");
        self.0.push(json!(["presets", crate::form::PRESETS]));
        for (i, n) in DAYS.iter().enumerate() {
            self.check(&format!("w{i}"), n, f.days[i]);
        }
        self.0.push(json!(["end_weekly"]));
    }
    pub fn form(&mut self, f: &Form, data: &Data) {
        use What::*;
        if !f.err.is_empty() {
            self.text(&f.err)
        }
        if matches!(f.what, Block(_) | Cat(_) | Series(_) | Task(_)) {
            self.input("name", "Nome", &f.name, "text");
        }
        if matches!(f.what, Block(_) | Transfer(_) | Series(_) | Task(_)) {
            let choices = categories(f, data);
            let names: Vec<_> = choices.iter().map(|id| data.cat(*id)).collect();
            if names.is_empty() {
                self.text("Cadastre ou reative uma categoria antes de salvar.");
            } else {
                self.select(
                    "cat",
                    "Categoria",
                    &names,
                    choices.iter().position(|v| *v == f.cat).unwrap_or(0),
                );
            }
        }
        if matches!(f.what, Block(_) | Series(_)) {
            self.input("date", "Data inicial", &f.date, "date");
            if matches!(f.what, Series(_)) {
                self.check("flexible", "Sem horário", f.flexible);
                self.0.push(json!(["when", "flexible"]));
                self.text("Aparece na agenda e na lista para concluir ao longo do dia, sem reservar tempo.");
                self.0.push(json!(["when", "timed"]));
            }
            self.input("start", "Início", &f.start, "time");
            self.input("end", "Fim", &f.end, "time");
            self.check("full", "Dia completo", f.full);
            self.text(format!("Passo de {} min. Se o fim for anterior ao início, o bloco termina no dia seguinte.",data.step));
            self.0.push(json!(["when", ""]));
        }
        match &f.what {
            Block(_) => self.check("locked", "Travar horário", f.locked),
            Cat(c) => {
                self.input("color", "Cor da categoria em #RRGGBB", &c.color, "text");
                self.check("flag", "Arquivada", f.flag);
                self.head("Preferências de geração");
                self.input("start", "Início da janela (opcional)", &f.start, "time");
                self.input("end", "Fim da janela (opcional)", &f.end, "time");
                self.input(
                    "duration",
                    "Bloco mínimo em minutos",
                    &f.duration,
                    "duration",
                );
                self.input("max", "Bloco máximo em minutos", &f.max, "duration");
            }
            Task(t) => {
                self.text(t.p.name());
                self.text(
                    "Faça a tarefa ao longo do dia. A duração é opcional e não reserva horário.",
                );
                self.select(
                    "frequency",
                    "Repetição",
                    &crate::form::FREQUENCIES,
                    f.frequency,
                );
                self.0.push(json!(["when", "multiple"]));
                self.input("times", "Vezes por dia", &f.times, "number");
                self.input("since", "Data inicial", &f.since, "date");
                self.text("A duração vale para cada execução. Marque o progresso na lista.");
                self.0.push(json!(["when", "cycle"]));
                self.input("interval", "Repetir a cada", &f.interval, "number");
                self.input("until", "Vigente até (opcional)", &f.until, "date");
                self.0.push(json!(["when", ""]));
                self.weekly(f);
                self.input(
                    "duration",
                    "Duração opcional em min ou h:mm",
                    &f.duration,
                    "duration",
                );
                self.0.push(json!(["when", "once"]));
                if t.p.kind != 0 {
                    self.input("date", "Dia dentro do período (opcional)", &f.date, "date");
                }
                self.check("flag", "Concluída", f.flag);
                self.0.push(json!(["when", ""]));
                self.select(
                    "icon",
                    "Ícone",
                    &[
                        "Sem ícone",
                        "[*] Destaque",
                        "[!] Prioridade",
                        "[>] Ação",
                        "[@] Contato",
                        "[+] Extra",
                    ],
                    f.icon,
                );
            }
            Series(s) => {
                self.input("times", "Vezes por dia", &f.times, "number");
                self.0.push(json!(["when", "slots"]));
                self.input("extra", "Outros inícios · hh:mm, hh:mm", &f.extra, "text");
                self.text(
                    "Deixe vazio para distribuir os horários após o primeiro. A duração é a mesma.",
                );
                self.0.push(json!(["when", ""]));
                self.input("until", "Vigente até (opcional)", &f.until, "date");
                self.input("duration", "Repetir a cada", &f.duration, "number");
                self.select(
                    "unit",
                    "Unidade",
                    &["Dias", "Semanas", "Meses", "Anos"],
                    f.unit,
                );
                if s.id > 0 && s.start < today() {
                    self.check("flag", "Manter o ciclo ao editar a série", f.flag)
                }
                self.weekly(f);
                self.text("Nos ciclos mensais e anuais vale o dia inicial, limitado ao último dia do mês.");
                self.head("Exceções");
                self.text(
                    "Uma exceção marca um horário específico ou cancela as ocorrências da data.",
                );
                for (d, v) in &s.exceptions {
                    self.text(format!(
                        "{} · {}",
                        date(*d),
                        v.map_or("Cancelada".into(), |(t, n)| range(t, n))
                    ));
                    if *d >= today() || s.start >= today() {
                        self.button("Remover exceção", &format!("unexcept:{}", date(*d)));
                    }
                }
                self.input("exdate", "Data da exceção", &f.exdate, "date");
                self.check("cancel", "Cancelar apenas nessa data", f.cancel);
                self.0.push(json!(["when", "exceptionTime"]));
                self.input("exfrom", "Novo início", &f.exfrom, "time");
                self.input("exto", "Novo fim", &f.exto, "time");
                self.0.push(json!(["when", ""]));
                self.button("Incluir exceção na edição", "except");
            }
            Split(_) => self.input(
                "duration",
                "Duração da primeira parte",
                &f.duration,
                "duration",
            ),
            Done(_) => {
                self.input(
                    "duration",
                    "Tempo realizado em min ou h:mm",
                    &f.duration,
                    "duration",
                );
                self.check("flag", "Usar horários reais no lugar da duração", f.flag);
                for (i, label) in ["Início real", "Fim real"].iter().enumerate() {
                    self.head(label);
                    let (d, t) = if i == 0 {
                        ("date", "start")
                    } else {
                        ("until", "end")
                    };
                    self.input(d, "Data", if i == 0 { &f.date } else { &f.until }, "date");
                    self.input(t, "Hora", if i == 0 { &f.start } else { &f.end }, "time");
                    self.input(&format!("zone{i}"), "Fuso horário", &f.zone[i], "text");
                    self.select(
                        &format!("off{i}"),
                        "Horário de verão",
                        &["Automático", "Primeira ocorrência", "Segunda ocorrência"],
                        f.offset[i],
                    );
                }
            }
            Transfer(id) => self.text(format!(
                "Os vínculos de {} serão transferidos e a categoria será excluída.",
                data.cat(*id)
            )),
        }
        if matches!(f.what, Task(_) | Block(_)) {
            self.input("note", "Anotações", &f.note, "multi");
        }
        self.0.push(json!(["form_buttons"]));
    }
}

pub fn categories(f: &Form, data: &Data) -> Vec<Id> {
    let mut ids = vec![];
    if matches!(f.what, What::Task(_)) {
        ids.push(0)
    }
    for (&id, c) in &data.cats {
        if matches!(f.what,What::Transfer(old) if old==id) {
            continue;
        }
        if !c.archived || id == f.cat {
            ids.push(id)
        }
    }
    ids
}
