use crate::{
    db::{self, Action},
    model::*,
    paper,
};
use anyhow::Result;
use std::path::Path;
// Apenas ensaios isolados e testes de compatibilidade com as versões anteriores.
pub fn categories(db: &rusqlite::Connection) -> Result<()> {
    db.execute_batch(
        "INSERT INTO categorias(id, nome, cor) VALUES
    (1,'Sono','#45558C'),
    (2,'Estudo','#12685C'),
    (3,'Alimentação','#994C16'),
    (4,'Tempo livre','#6B4B88'),
    (5,'Hobby','#9B3458');",
    )?;
    Ok(())
}
pub fn sample(path: &Path, dir: &Path) -> Result<()> {
    let mut db = db::open(path)?;
    categories(&db)?;
    let d = today();
    let p = Period::daily(d);
    let w = Period::new(1, d, 1);
    let rev = db::revision(&db)?;
    let mut b = Block::new(2, d, 540, 90);
    b.name = "Revisar exercícios".into();
    b.inform(80);
    let mut b2 = Block::new(5, d, 1035, 45);
    b2.name = "Prática de violão".into();
    let s = Series {
        flexible: None,
        extra: vec![1110],
        id: 0,
        cat: 2,
        title: "Encontro de estudo".into(),
        mask: 127,
        t: 840,
        n: 60,
        start: d,
        end: None,
        unit: 2,
        every: 2,
        base: d,
        exceptions: Map::new(),
    };
    for a in [
        Action::Plan(
            p,
            Some(Map::from([(1, 480), (2, 240), (3, 90), (4, 45), (5, 60)])),
        ),
        Action::Plan(w, Some(Map::from([(2, 720), (3, 630)]))),
        Action::save(b),
        Action::save(b2),
        Action::SaveSeries(s),
        Action::Task(Task {
            rule: None,
            id: 0,
            p,
            cat: 2,
            day: Some(d),
            title: "Revisão de álgebra".into(),
            note: "Conferir respostas".into(),
            icon: 2,
            minutes: Some(90),
            done: true,
        }),
        Action::Task(Task {
            rule: None,
            id: 0,
            p: w,
            cat: 0,
            day: None,
            title: "Resolver pendência".into(),
            note: String::new(),
            icon: 3,
            minutes: None,
            done: false,
        }),
        Action::Note(d, "Separar o material da aula.".into()),
    ] {
        db::apply(&mut db, &a, rev)?;
    }
    let mut recurring = crate::form::Form::task(p, 0);
    recurring.name = "Pausa para alongar".into();
    recurring.times = "3".into();
    recurring.frequency = 2;
    recurring.duration = "5".into();
    let action = recurring.make(&db::load(&db)?)?.0;
    let saved = db::apply(&mut db, &action, rev)?;
    let id = saved.tasks.last().unwrap().id;
    let data = db::apply(&mut db, &Action::Progress(id, d, 1), rev)?;
    for period in [p, w] {
        let blocks = data.projected(period);
        let draft = paper::draft(&data, period, &blocks);
        let pages = paper::layout(&data, period, &blocks, &draft)?;
        paper::save(&dir.join(format!("{}.pdf", TYPES[period.kind])), &pages)?;
    }
    Ok(())
}
