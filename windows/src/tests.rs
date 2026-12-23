use super::{
    db::{Action::*, *},
    generate::*,
    model::*,
    paper::*,
    zones::*,
};
use anyhow::Result;
use rusqlite::Connection;
use std::{
    fs,
    path::PathBuf,
    sync::atomic::{AtomicUsize, Ordering},
};
fn d() -> Day {
    Day::from_ymd_opt(2028, 2, 29).unwrap()
}
#[test]
fn generated_blocks_match_reference() -> Result<()> {
    let mut count = 0;
    let mut data = load(&empty()?)?;
    let night = data.cats.get_mut(&1).unwrap();
    night.min = Some(60);
    night.from = Some(1320);
    night.to = Some(420);
    let reading = data.cats.get_mut(&2).unwrap();
    reading.min = Some(30);
    reading.max = Some(90);
    reading.from = Some(480);
    reading.to = Some(780);
    let mut fixed = series();
    fixed.base = d();
    fixed.start = d();
    fixed.id = 1;
    data.series.push(fixed);
    data.gaps.push((d(), 600, 645));
    for line in include_str!("../geracao-referencia.tsv").lines() {
        let mut fields = line.splitn(4, ' ');
        let k: usize = fields.next().unwrap().parse()?;
        data.step = fields.next().unwrap().parse()?;
        let mode: i32 = fields.next().unwrap().parse()?;
        let p = Period::new(k, d(), 1);
        let f = p.days();
        data.plans = Map::from([(
            p,
            Map::from([
                (1, (430 + mode * 10) * f),
                (2, (105 + mode * 17) * f),
                (3, (55 + mode * 10) * f),
            ]),
        )]);
        let g = generate(&data, p, false)?;
        let computed = g
            .blocks
            .iter()
            .map(|b| format!("{},{},{},{}", b.cat, b.d, b.t, b.n))
            .collect::<Vec<_>>()
            .join(" ");
        let expected = fields.next().unwrap();
        assert_eq!(
            computed, expected,
            "período {k} · passo {} · variação {mode}",
            data.step
        );
        count += 1;
    }
    assert_eq!(count, 48);
    Ok(())
}
fn p() -> Period {
    Period::daily(d())
}
#[test]
fn reject_changed_backup() -> Result<()> {
    let dir = fixture();
    let mut store = Store::new(&dir.join("local.db"))?;
    let path = dir.join("copia.db");
    store.run(&Export(path.clone()))?;
    store.run(&Note(d(), "Mais recente".into()))?;
    store.run(&Preview(path.clone()))?;
    fs::write(&path, b"Incompleto")?;
    assert!(store.run(&Restore).is_err());
    assert_eq!(store.run(&Refresh)?.0.notes[&d()], "Mais recente");
    Ok(())
}
#[test]
fn repeated_series_update_and_stop() -> Result<()> {
    let mut db = empty()?;
    let mut s = series();
    s.start = day(today(), 5);
    s.base = s.start;
    let data = run(&mut db, SaveSeries(s))?;
    let mut s = data.series[0].clone();
    s.every = 3;
    s.exceptions.insert(month(s.start, 3), Some((780, 30)));
    let data = run(&mut db, SaveSeries(s.clone()))?;
    assert_eq!(data.series.len(), 1);
    assert_eq!(data.series[0].on(month(s.start, 3)), Some((780, 30)));
    assert_eq!(data.series[0].on(month(s.start, 2)), None);
    assert!(run(&mut db, Stop(s))?.series.is_empty());
    Ok(())
}
#[test]
fn long_calendar_and_volume() -> Result<()> {
    let mut db = empty()?;
    let tx = db.transaction()?;
    for i in 0..1460 {
        tx.execute("INSERT INTO blocos(categoria_id,data_inicio,inicio_min,duracao_min,origem) VALUES(2,?,600,60,'MANUAL')",[day(d(),i)])?;
    }
    tx.commit()?;
    let start = std::time::Instant::now();
    let data = load(&db)?;
    let b = data.projected(p());
    assert_eq!(b.len(), 1);
    println!(
        "Leitura e projeção com 1460 blocos em {:?}",
        start.elapsed()
    );
    Ok(())
}
fn fixture() -> PathBuf {
    static SEQ: AtomicUsize = AtomicUsize::new(0);
    let root = std::env::temp_dir().join(format!(
        "RotinaRust-{}-{}-{}",
        std::process::id(),
        chrono::Local::now().timestamp_micros(),
        SEQ.fetch_add(1, Ordering::Relaxed)
    ));
    fs::create_dir(&root).unwrap();
    root
}
pub(crate) fn empty() -> Result<Connection> {
    let mut db = Connection::open_in_memory()?;
    db.execute_batch("PRAGMA foreign_keys=ON;")?;
    super::db::migrate(&mut db, 7)?;
    super::trial::categories(&db)?;
    Ok(db)
}
fn run(db: &mut Connection, a: Action) -> Result<Data> {
    let rev = revision(db)?;
    apply(db, &a, rev)
}
fn task() -> super::model::Task {
    super::model::Task {
        rule: None,
        id: 0,
        p: p(),
        day: Some(d()),
        cat: 2,
        title: "Exercícios".into(),
        note: "Ação".into(),
        icon: 2,
        minutes: Some(45),
        done: true,
    }
}
fn series() -> Series {
    let start = Day::from_ymd_opt(2027, 12, 31).unwrap();
    Series {
        flexible: None,
        extra: vec![],
        id: 0,
        cat: 3,
        title: "Encontro".into(),
        start,
        base: start,
        unit: 2,
        every: 2,
        end: None,
        mask: 127,
        t: 540,
        n: 60,
        exceptions: Map::new(),
    }
}
#[test]
fn calendar() {
    assert_eq!(Period::new(2, d(), 1).cap(), 29 * 1440);
    for (y, m, n) in [(2027, 2, 28), (2028, 2, 29), (2028, 4, 30), (2028, 12, 31)] {
        assert_eq!(
            Period::new(2, Day::from_ymd_opt(y, m, 1).unwrap(), 1).days(),
            n
        )
    }
    assert_eq!(week(d(), 7), day(d(), -2));
    assert_eq!(week(d(), 1), day(d(), -1));
    assert_eq!(number("1:30").unwrap(), 90);
    assert!(number("2:70").is_err());
    assert!(parse_day("29/02/2027").is_err());
    assert!(minute("24:00").is_err());
}
#[test]
fn crossing_midnight() {
    let mut b = Block::new(1, d(), 1380, 180);
    assert_eq!(b.minutes(p()), 60);
    assert_eq!(b.minutes(Period::daily(day(d(), 1))), 120);
    b.inform(89);
    assert_eq!(b.actual_minutes(p()), 30);
    assert_eq!(b.actual_minutes(Period::daily(day(d(), 1))), 59);
    b.inform(0);
    assert!(b.done());
}
#[test]
fn daylight_saving_and_timezones() -> Result<()> {
    let z = "America/New_York";
    let a = Day::from_ymd_opt(2024, 3, 10).unwrap();
    assert!(resolve(a, 150, z, 0).is_err());
    assert_eq!(
        parts(resolve(a, 90, z, 0)?, resolve(a, 210, z, 0)?, z)?[0].n,
        60
    );
    let b = Day::from_ymd_opt(2024, 11, 3).unwrap();
    assert!(resolve(b, 90, z, 0).is_err());
    assert_eq!(
        parts(resolve(b, 90, z, 1)?, resolve(b, 90, z, 2)?, z)?[0].n,
        60
    );
    let v = parts(
        resolve(d(), 1380, "America/Sao_Paulo", 0)?,
        resolve(day(d(), 1), 240, "UTC", 0)?,
        "America/Sao_Paulo",
    )?;
    assert_eq!(v.len(), 2);
    assert_eq!(v[0].n + v[1].n, 120);
    Ok(())
}
#[test]
fn monthly_and_leap() {
    let mut s = series();
    assert_eq!(s.next(day(s.base, 1)), Some(d()));
    assert!(s.on(month(s.base, 1)).is_none());
    assert!(s.on(month(s.base, 4)).is_some());
    assert!(s.on(month(s.base, 8)).is_some());
    s.exceptions.insert(d(), None);
    assert_eq!(s.upcoming(day(s.base, 1))[0], month(s.base, 4));
    s.base = d();
    s.start = d();
    s.unit = 3;
    s.every = 1;
    s.exceptions.clear();
    assert!(s.on(month(d(), 48)).is_some());
    assert!(s.on(month(d(), 12)).is_some());
}
#[test]
fn weekly_and_conflicts() {
    let mut s = series();
    s.base = week(d(), 7);
    s.start = d();
    s.unit = 1;
    s.mask = 2 | 64;
    s.end = Some(day(d(), 14));
    assert!(s.on(d()).is_some());
    assert!(s.on(day(d(), 7)).is_none());
    assert!(s.on(day(d(), 12)).is_some());
    assert!(s.on(day(d(), 14)).is_some());
    assert!(s.on(day(d(), 28)).is_none());
    let mut a = series();
    let mut b = a.clone();
    b.start = month(a.start, 1);
    b.base = b.start;
    b.every = 3;
    b.exceptions.insert(month(a.base, 4), None);
    assert_eq!(a.conflict(&b, false), Some(month(a.base, 10)));
    assert_eq!(b.conflict(&a, false), Some(month(a.base, 10)));
    a.unit = 0;
    b.unit = 0;
    a.every = 6;
    b.every = 10;
    b.start = day(a.start, 2);
    b.base = b.start;
    assert_eq!(a.conflict(&b, false), Some(day(a.start, 12)));
    b.start = day(a.start, 1);
    b.base = b.start;
    assert!(a.conflict(&b, false).is_none());
    a.t = 1380;
    a.n = 120;
    b.t = 45;
    assert_eq!(a.conflict(&b, false), Some(b.start));
}
#[test]
fn no_defaults_on_first_or_later_open() -> Result<()> {
    let root = fixture();
    let path = root.join("nova.db");
    {
        let mut db = open(&path)?;
        assert!(load(&db)?.cats.is_empty());
        let mut task = task();
        task.cat = 0;
        run(&mut db, Action::Task(task))?;
        let data = run(
            &mut db,
            Category(Cat {
                name: "Sono".into(),
                color: "#45558C".into(),
                ..Default::default()
            }),
        )?;
        assert_eq!(data.cats.len(), 1);
        export(&db, &root.join("manual.db"))?;
    }
    let mut db = open(&path)?;
    assert_eq!(load(&db)?.cats[&1].name, "Sono");
    assert_eq!(load(&read_copy(&root.join("manual.db"))?)?.cats.len(), 1);
    run(&mut db, RemoveCat(1, None))?;
    drop(db);
    let data = load(&open(&path)?)?;
    assert!(data.cats.is_empty());
    assert_eq!(data.tasks.len(), 1);
    Ok(())
}

#[test]
fn cleanup_preserves_customizations_and_links() -> Result<()> {
    let path = fixture().join("anterior.db");
    let mut db = Connection::open(&path)?;
    super::db::migrate(&mut db, 4)?;
    super::trial::categories(&db)?;
    db.execute_batch(
        "UPDATE categorias SET nome='estudo' WHERE id=2;
        UPDATE categorias SET cor='#212121' WHERE id=3;
        UPDATE categorias SET bloco_minimo_min=20 WHERE id=4;
        INSERT INTO categorias(id,nome,cor) VALUES(6,'Minha rotina','#123456');
        INSERT INTO organogramas(id,tipo,inicio) VALUES(1,'DIA','2028-02-29');
        INSERT INTO itens_organograma VALUES(1,5,30);",
    )?;
    drop(db);
    let db = open(&path)?;
    let data = load(&db)?;
    assert!(!data.cats.contains_key(&1));
    for id in [2, 3, 4, 6] {
        assert!(!data.cats[&id].archived);
    }
    assert_eq!(data.cats[&2].name, "estudo");
    assert_eq!(data.cats[&3].color, "#212121");
    assert_eq!(data.cats[&4].min, Some(20));
    assert!(data.cats[&5].archived);
    assert_eq!(data.plans[&p()][&5], 30);
    assert!(!db.prepare("PRAGMA foreign_key_check")?.exists([])?);
    Ok(())
}

#[test]
fn flexible_commitments_and_print() -> Result<()> {
    use super::form::{Form, What};
    let mut db = empty()?;
    let data = run(&mut db, Plan(p(), Some(Map::from([(2, 120)]))))?;
    let schedule = generate(&data, p(), false)?.blocks;
    let mut f = Form::fixed(&data, d());
    f.name = "Conferir material".into();
    f.start.clear();
    assert!(f.make(&data).is_err());
    f.end.clear();
    f.times = "3".into();
    f.unit = 0;
    let data = run(&mut db, f.make(&data)?.0)?;
    let s = &data.series[0];
    let id = s.id;
    assert_eq!(s.hours_label(), "Sem horário");
    assert!(s.times(d()).next().is_none());
    assert_eq!(s.upcoming(d())[0], d());
    assert!(data.projected(p()).is_empty());
    assert_eq!(generate(&data, p(), false)?.blocks, schedule);
    assert_eq!(data.flexible(p())[0].goal, 3);
    let edit = Form::new(What::Series(s.clone()));
    assert!(edit.flexible);
    assert_eq!(edit.times, "3");
    assert!(run(&mut db, FixedProgress(id, day(d(), -1), 1)).is_err());
    assert!(run(&mut db, FixedProgress(id, d(), -1)).is_err());
    run(&mut db, FixedProgress(id, d(), 1))?;
    run(&mut db, FixedProgress(id, d(), 1))?;
    run(&mut db, FixedProgress(id, d(), 1))?;
    assert!(run(&mut db, FixedProgress(id, d(), 1)).is_err());
    let data = run(&mut db, FixedProgress(id, d(), -1))?;
    assert_eq!(data.flexible(p())[0].done, 2);
    assert_eq!(data.flexible(Period::daily(day(d(), 1)))[0].done, 0);
    for period in [p(), Period::new(1, d(), 1)] {
        let pages = layout(&data, period, &[], &[])?;
        let text = format!("{pages:?}");
        assert_eq!(
            text.matches("Conferir material").count(),
            data.flexible(period).len()
        );
        assert!(text.contains("Fixo sem horário") && text.contains("2 de 3"));
        assert!(!text.contains("08:00"));
    }
    let data = run(&mut db, Clear(p()))?;
    assert_eq!(data.flexible(p())[0].done, 2);
    let mut edit = Form::new(What::Series(data.series[0].clone()));
    edit.name = "Rever material".into();
    edit.times = "1".into();
    assert!(run(&mut db, edit.make(&data)?.0).is_err());
    edit.times = "4".into();
    let data = run(&mut db, edit.make(&data)?.0)?;
    let e = &data.flexible(p())[0];
    assert_eq!((e.done, e.goal), (2, 4));
    assert_eq!(e.series.title, "Rever material");
    let data = run(&mut db, Action::save(Block::new(1, d(), 480, 60)))?;
    assert_eq!(data.projected(p()).len(), 1);
    Ok(())
}
#[test]
fn flexible_exceptions_and_backup() -> Result<()> {
    use super::form::Form;
    let dir = fixture();
    let path = dir.join("agenda.db");
    let mut db = open(&path)?;
    super::trial::categories(&db)?;
    let data = load(&db)?;
    let mut f = Form::fixed(&data, d());
    f.name = "Rotina livre".into();
    f.flexible = true;
    f.full = true;
    f.extra = "16:00".into();
    f.unit = 0;
    f.times = "2".into();
    let SaveSeries(mut s) = f.make(&data)?.0 else {
        unreachable!()
    };
    s.exceptions.insert(d(), None);
    s.exceptions.insert(day(d(), 1), Some((600, 30)));
    let data = run(&mut db, SaveSeries(s))?;
    let s = &data.series[0];
    let id = s.id;
    assert_eq!(s.upcoming(d())[0], day(d(), 1));
    assert!(data.flexible(p()).is_empty());
    let exception = Period::daily(day(d(), 1));
    assert!(data.flexible(exception).is_empty());
    assert_eq!(data.projected(exception)[0].t, 600);
    assert!(run(&mut db, FixedProgress(id, day(d(), 1), 1)).is_err());
    assert!(run(&mut db, Action::save(Block::new(2, day(d(), 1), 600, 30))).is_err());
    let next = day(d(), 2);
    run(&mut db, FixedProgress(id, next, 1))?;
    drop(db);
    let db = open(&path)?;
    assert_eq!(load(&db)?.flexible(Period::daily(next))[0].done, 1);
    let data = load(&read_copy(&path)?)?;
    assert_eq!(data.flexible(Period::daily(next))[0].done, 1);
    Ok(())
}
#[test]
fn migrations_and_restore() -> Result<()> {
    for v in [1, 2, 3, 4, 5, 6] {
        let dir = fixture();
        let old = dir.join("old.db");
        let mut src = Connection::open(&old)?;
        super::db::migrate(&mut src, v)?;
        super::trial::categories(&src)?;
        src.execute("INSERT INTO anotacoes VALUES('2028-02-29','Histórico')", [])?;
        src.execute(
            "INSERT INTO compromissos_fixos VALUES(1,3,'Almoço',2,720,60,'2028-01-01',NULL)",
            [],
        )?;
        if v > 1 {
            src.execute("INSERT INTO tarefas VALUES (1,'DIA','2028-02-29',2,'2028-02-29','Teste','','ACAO',30,0)",[])?;
        }
        if v == 6 {
            src.execute_batch(
                "INSERT INTO organogramas(tipo,inicio) VALUES('DIA','2028-02-29');
                INSERT INTO itens_organograma VALUES(1,2,720);",
            )?;
        }
        drop(src);
        let backup = dir.join("copia.db");
        fs::copy(&old, &backup)?;
        let db = open(&old)?;
        let data = load(&db)?;
        assert_eq!(data.notes[&d()], "Histórico");
        if v < 5 {
            assert_eq!(data.cats.len(), if v == 1 { 1 } else { 2 });
            assert!(data.cats.values().all(|c| c.archived));
        } else {
            assert_eq!(data.cats.len(), 5);
            assert!(data.cats.values().all(|c| !c.archived));
        }
        assert_eq!(data.series[0].on(d()), Some((720, 60)));
        if v == 6 {
            assert_eq!(data.options(p()).schedule, Set::from([2]));
            assert_eq!(generate(&data, p(), false)?.quota[&2], 720);
        }
        assert!(data.series[0].on(d()).is_some());
        assert_eq!(data.tasks.len(), usize::from(v > 1));
        let mut store = Store::new(&dir.join("store.db"))?;
        store.run(&Preview(backup.clone()))?;
        assert!(store.run(&Refresh)?.0.notes.is_empty());
        let data = store.run(&Restore)?.0;
        assert_eq!(data.notes[&d()], "Histórico");
        let bad = Connection::open(&backup)?;
        bad.execute_batch("CREATE TABLE extra (id INTEGER)")?;
        drop(bad);
        assert!(read_copy(&backup).is_err());
    }
    Ok(())
}
#[test]
fn integrity_reassignment_and_undo() -> Result<()> {
    let path = fixture().join("test.db");
    super::trial::categories(&open(&path)?)?;
    let mut s = Store::new(&path)?;
    s.run(&Plan(p(), Some(Map::from([(2, 60), (3, 20)]))))?;
    s.run(&Action::Task(task()))?;
    s.run(&Action::save(Block::new(2, d(), 60, 45)))?;
    assert!(s.run(&RemoveCat(2, None)).is_err());
    let data = s.run(&RemoveCat(2, Some(3)))?.0;
    assert_eq!(data.plans[&p()][&3], 80);
    assert_eq!(data.tasks[0].cat, 3);
    assert_eq!(data.blocks[0].cat, 3);
    let data = s.run(&Undo)?.0;
    assert_eq!(data.tasks[0].cat, 2);
    assert_eq!(data.plans[&p()][&2], 60);
    let other = Connection::open(&path)?;
    other.execute("UPDATE configuracoes SET granularidade_min=30", [])?;
    assert!(s.run(&Clear(p())).is_err());
    assert_eq!(s.run(&Refresh)?.0.tasks.len(), 1);
    Ok(())
}
#[test]
fn weekly_and_daily_tasks() -> Result<()> {
    let mut db = empty()?;
    let w = Period::new(1, d(), 1);
    let mut t = task();
    run(&mut db, Action::Task(t.clone()))?;
    t.p = w;
    t.day = None;
    t.cat = 0;
    t.minutes = None;
    t.title = "Avulsa".into();
    run(&mut db, Action::Task(t.clone()))?;
    let data = run(&mut db, SaveSeries(series()))?;
    for span in [p(), w] {
        let blocks = data.projected(span);
        let pages = layout(&data, span, &blocks, &draft(&data, span, &blocks))?;
        let text = format!("{pages:?}");
        assert_eq!(text.matches("Encontro").count(), 1);
        assert_eq!(text.matches("Avulsa").count(), usize::from(span == w));
        assert!(text.contains("Exercícios") && text.contains("Ação") && text.contains("[!]"));
        assert!(pdf(&pages)?.starts_with(b"%PDF-1.4"));
    }
    let data = run(&mut db, Clear(p()))?;
    assert_eq!(data.tasks.len(), 1);
    assert_eq!(data.tasks[0].p, w);
    assert_eq!(data.series.len(), 1);
    Ok(())
}

#[test]
fn task_intervals_and_one_day_goals() -> Result<()> {
    use crate::form::Form;
    let mut db = empty()?;
    let data = load(&db)?;
    let mut f = Form::task(p(), 0);
    f.name = "Avulsa".into();
    f.frequency = 1;
    f.times = "0".into();
    assert!(f.make(&data).is_err());
    f.times = "4".into();
    let data = run(&mut db, f.make(&data)?.0)?;
    assert_eq!(task_totals(&data.checklist(p())), (0, 4));
    assert!(data.checklist(Period::daily(day(d(), 1))).is_empty());
    f.frequency = 4;
    f.interval = "2".into();
    f.times = "1".into();
    f.until = date(month(d(), 4));
    let data = run(&mut db, f.make(&data)?.0)?;
    for m in 1..=6 {
        let entries = data.checklist(Period::daily(month(d(), m)));
        assert_eq!(entries.len(), usize::from(m == 2 || m == 4));
    }
    let mut fixed = Form::fixed(&data, day(d(), 7));
    fixed.name = "Blocos".into();
    fixed.times = "3".into();
    fixed.unit = 0;
    let data = run(&mut db, fixed.make(&data)?.0)?;
    let day_with_slots = Period::daily(day(d(), 7));
    assert_eq!(data.projected(day_with_slots).len(), 3);
    fixed.extra = "08:30, 12:30".into();
    assert!(fixed.make(&data).is_err());
    fixed.full = true;
    assert!(fixed.make(&data).is_err());
    Ok(())
}
#[test]
fn recurring_checklist_counts_are_independent_and_printable() -> Result<()> {
    use crate::form::{Form, What};
    let mut db = empty()?;
    let w = Period::new(1, d(), 1);
    let mut f = Form::task(w, 0);
    f.name = "Caminhada".into();
    f.frequency = 3;
    f.times = "2".into();
    f.duration = "15".into();
    f.since = date(w.start);
    f.days = [true, false, true, false, true, false, false];
    let action = f.make(&load(&db)?)?.0;
    let data = run(&mut db, action)?;
    let id = data.tasks[0].id;
    assert_eq!(task_totals(&data.checklist(w)), (0, 6));
    assert_eq!(data.checklist(w).iter().map(Tick::minutes).sum::<i64>(), 90);
    assert!(run(&mut db, Progress(id, day(w.start, 1), 1)).is_err());
    run(&mut db, Progress(id, w.start, 1))?;
    run(&mut db, Progress(id, w.start, 1))?;
    assert!(run(&mut db, Progress(id, w.start, 1)).is_err());
    let data = run(&mut db, Progress(id, day(w.start, 2), 1))?;
    assert_eq!(task_totals(&data.checklist(w)), (3, 6));
    assert_eq!(
        task_totals(&data.checklist(Period::daily(day(w.start, 4)))),
        (0, 2)
    );
    assert_eq!(
        task_totals(&data.checklist(Period::daily(day(w.start, 7)))),
        (0, 2)
    );
    let pages = layout(&data, w, &[], &[])?;
    let rendered = format!("{pages:?}");
    assert_eq!(rendered.matches("Caminhada").count(), 3);
    assert!(rendered.contains("1 de 2"));
    assert!(pdf(&pages)?.starts_with(b"%PDF"));
    let mut edit = Form::new(What::Task(data.tasks[0].clone()));
    edit.note = "Ao ar livre".into();
    let changed = run(&mut db, edit.make(&data)?.0)?;
    assert_eq!(task_totals(&changed.checklist(w)), (3, 6));
    edit.times = "1".into();
    assert!(edit.make(&changed).is_err());
    let data = run(&mut db, Progress(id, w.start, -1))?;
    assert_eq!(task_totals(&data.checklist(w)), (2, 6));
    let backup = fixture().join("progresso.db");
    export(&db, &backup)?;
    let data = load(&read_copy(&backup)?)?;
    assert_eq!(task_totals(&data.checklist(w)), (2, 6));
    let data = run(&mut db, Clear(Period::daily(w.start)))?;
    assert!(data.checklist(Period::daily(w.start)).is_empty());
    assert_eq!(task_totals(&data.checklist(w)), (1, 4));
    Ok(())
}
#[test]
fn fixed_time_slots_are_independent_and_protected() -> Result<()> {
    let mut db = empty()?;
    let mut s = series();
    s.base = d();
    s.start = d();
    s.unit = 0;
    s.every = 1;
    s.t = 480;
    s.n = 30;
    s.extra = vec![780, 1080];
    s.exceptions.insert(day(d(), 1), None);
    s.exceptions.insert(day(d(), 2), Some((720, 45)));
    let data = run(&mut db, SaveSeries(s.clone()))?;
    assert_eq!(data.projected(Period::daily(day(d(), 1))).len(), 0);
    assert_eq!(data.projected(Period::daily(day(d(), 2))).len(), 1);
    let mut slots = data.projected(p());
    assert_eq!(slots.len(), 3);
    assert!(run(&mut db, Action::save(Block::new(1, d(), 795, 15))).is_err());
    let mut clash = s.clone();
    clash.t = 1080;
    clash.extra.clear();
    assert!(run(&mut db, SaveSeries(clash)).is_err());
    let mut night = s.clone();
    night.t = 0;
    night.extra = vec![1425];
    assert!(night.conflict(&night, true).is_some());
    for i in [0, 2] {
        slots[i].inform(15);
        run(&mut db, Action::save(slots[i].clone()))?;
    }
    let data = load(&db)?;
    let slots = data.projected(p());
    assert_eq!(
        slots.iter().map(Block::done).collect::<Vec<_>>(),
        vec![true, false, true]
    );
    let pages = layout(&data, p(), &slots, &draft(&data, p(), &slots))?;
    assert_eq!(format!("{pages:?}").matches("Encontro").count(), 3);
    for i in 1..=3 {
        assert!(format!("{pages:?}").contains(&format!("Fixo {i}/3")));
    }
    let mut lines = draft(&data, p(), &slots);
    lines[1].from = "12:30".into();
    assert!(changes(&data, p(), &slots, &lines).is_err());
    Ok(())
}
#[test]
fn migrate_v3_with_completed_blocks() -> Result<()> {
    let root = fixture();
    let path = root.join("v3.db");
    let mut db = Connection::open(&path)?;
    super::db::migrate(&mut db, 3)?;
    super::trial::categories(&db)?;
    db.execute_batch(
        "INSERT INTO compromissos_fixos VALUES(1,3,'Teste',127,720,30,'2028-02-01',NULL);
        INSERT INTO blocos VALUES(42,3,'2028-02-29',720,30,'Teste','','FIXO',1,0,0);
        INSERT INTO realizado_diario VALUES(42,'2028-02-29',25,NULL,NULL,NULL);",
    )?;
    drop(db);
    let db = open(&path)?;
    let data = load(&db)?;
    assert_eq!(data.projected(p()).len(), 1);
    assert_eq!(data.blocks[0].actual_minutes(p()), 25);
    assert!(fs::read_dir(&root)?.flatten().any(|e| e
        .file_name()
        .to_string_lossy()
        .starts_with("antes-do-Rust-v3")));
    Ok(())
}

#[test]
fn protected_print_and_splits() -> Result<()> {
    let mut db = empty()?;
    run(&mut db, SaveSeries(series()))?;
    let b = Block::new(1, day(d(), -1), 1380, 120);
    let data = run(&mut db, Action::save(b))?;
    let blocks = data.projected(p());
    let mut lines = draft(&data, p(), &blocks);
    lines[0].to = "01:30".into();
    let change = changes(&data, p(), &blocks, &lines)?;
    assert_eq!(run(&mut db, change)?.blocks[0].n, 150);
    lines[1].from = "08:30".into();
    assert!(changes(&data, p(), &blocks, &lines).is_err());
    lines.pop();
    assert!(changes(&data, p(), &blocks, &lines).is_err());
    Ok(())
}
#[test]
fn generator_and_protections() -> Result<()> {
    let mut db = empty()?;
    let mut b = Block::new(2, d(), 480, 60);
    b.inform(30);
    run(&mut db, Action::save(b))?;
    run(&mut db, Action::Task(task()))?;
    run(&mut db, SaveSeries(series()))?;
    run(&mut db, Plan(p(), Some(Map::from([(2, 150), (3, 60)]))))?;
    let mut locked = Block::new(4, d(), 900, 30);
    locked.locked = true;
    let data = run(&mut db, Action::save(locked))?;
    assert!(run(&mut db, Action::save(Block::new(1, d(), 570, 30))).is_err());
    let g = generate(&data, p(), false)?;
    assert_eq!(g.blocks, generate(&data, p(), false)?.blocks);
    assert!(g.blocks.iter().any(|b| b.locked));
    assert_eq!(g.blocks.iter().map(|b| b.n).sum::<i32>(), 240);
    let data = run(&mut db, g.action)?;
    let g = generate(&data, p(), true)?;
    let data = run(&mut db, g.action)?;
    assert_eq!(data.projected(p()).len(), 3);
    assert_eq!(data.tasks.len(), 1);
    assert!(data.blocks.iter().any(Block::done));
    assert!(!data.blocks.iter().any(|b| b.locked));
    let id = data
        .blocks
        .iter()
        .find(|b| b.origin == "GERADO")
        .unwrap()
        .id;
    let data = run(
        &mut db,
        Blocks {
            delete: vec![id],
            save: vec![],
            reserve: true,
            clear: None,
        },
    )?;
    assert_eq!(data.gaps.len(), 1);
    assert!(run(&mut db, Release(d(), data.gaps[0].1))?.gaps.is_empty());
    Ok(())
}
#[test]
fn reference_goals_and_only_fixed() -> Result<()> {
    let mut db = empty()?;
    let mut t = task();
    t.done = false;
    t.minutes = None;
    run(&mut db, Action::Task(t))?;
    let mut s = series();
    s.start = d();
    s.base = d();
    let data = run(&mut db, SaveSeries(s))?;
    let base = generate_mode(&data, p(), false, true)?;
    assert_eq!(base.blocks.len(), 1);
    assert!(base.blocks[0].fixed.is_some());
    assert!(without_time(&data, p())[0].contains("Exercícios"));
    let quotas = Map::from([(1, 780), (2, 720)]);
    let mut opts = PlanOptions::default();
    let data = run(&mut db, Schedule(p(), quotas.clone(), opts.clone()))?;
    assert_eq!(generate(&data, p(), false)?.blocks, base.blocks);
    assert_eq!(data.plans[&p()][&2], 720);
    assert!(format!("{:?}", layout(&data, p(), &[], &[])?).contains("referência"));
    opts.schedule.insert(2);
    let data = run(&mut db, Schedule(p(), quotas.clone(), opts.clone()))?;
    let proposal = generate(&data, p(), false)?;
    assert_eq!(
        proposal
            .blocks
            .iter()
            .filter(|b| b.cat == 2)
            .map(|b| b.n)
            .sum::<i32>(),
        720
    );
    assert!(!proposal.blocks.iter().any(|b| b.cat == 1));
    let data = run(&mut db, proposal.action)?;
    assert!(!data.blocks.is_empty());
    let simple = generate_mode(&data, p(), true, true)?;
    assert_eq!(simple.blocks.len(), 1);
    let data = run(&mut db, simple.action)?;
    assert_eq!(data.tasks.len(), 1);
    assert_eq!(data.plans[&p()], quotas);
    assert_eq!(data.options(p()), opts);
    assert_eq!(data.blocks.len(), 1);
    assert!(data.blocks[0].fixed.is_some());
    opts.schedule.insert(1);
    assert!(run(&mut db, Schedule(p(), quotas, opts)).is_err());
    assert_eq!(load(&db)?.options(p()).schedule, Set::from([2]));
    Ok(())
}
#[test]
fn weekly_rest_and_average() -> Result<()> {
    let mut db = empty()?;
    let w = Period::new(1, d(), 1);
    let opts = PlanOptions {
        schedule: Set::from([2]),
        off: Set::from([2, 6]),
    };
    let q = Map::from([(1, 420), (2, 3600)]);
    let data = run(&mut db, Schedule(w, q.clone(), opts.clone()))?;
    assert_eq!(data.options(w), opts);
    assert_eq!(opts.daily_hint(w, 3600), "12h");
    let proposal = generate(&data, w, false)?;
    assert_eq!(proposal.free, 7 * 1440 - 3600);
    for i in 0..7 {
        let one = Period::daily(day(w.start, i));
        let expected = if opts.off.contains(&i) { 0 } else { 720 };
        assert_eq!(
            proposal.blocks.iter().map(|b| b.minutes(one)).sum::<i32>(),
            expected
        );
        assert_eq!(
            generate(&data, one, false)?
                .blocks
                .iter()
                .map(|b| b.minutes(one))
                .sum::<i32>(),
            expected
        );
    }
    let dir = fixture();
    let path = dir.join("metas.db");
    export(&db, &path)?;
    let copy = load(&read_copy(&path)?)?;
    assert_eq!(copy.options(w), opts);
    let data = run(
        &mut db,
        Schedule(
            w,
            q,
            PlanOptions {
                schedule: Set::from([2]),
                off: (0..7).collect(),
            },
        ),
    )?;
    let empty_week = generate(&data, w, false)?;
    assert_eq!(empty_week.free, w.cap());
    assert!(empty_week.blocks.is_empty());
    Ok(())
}
#[test]
fn dates_do_not_copy_the_first_day() -> Result<()> {
    let mut db = empty()?;
    let w = Period::new(1, d(), 1);
    let first = Period::daily(w.start);
    let third = Period::daily(day(w.start, 2));
    run(&mut db, Plan(first, Some(Map::from([(2, 600)]))))?;
    let data = run(&mut db, Plan(third, Some(Map::from([(2, 720)]))))?;
    let g = generate(&data, w, false)?;
    assert_eq!(g.quota[&2], 1320);
    assert_eq!(g.blocks.iter().map(|b| b.minutes(first)).sum::<i32>(), 600);
    assert_eq!(g.blocks.iter().map(|b| b.minutes(third)).sum::<i32>(), 720);
    assert_eq!(g.free, w.cap() - 1320);
    Ok(())
}
#[test]
fn quotas_limits_and_rounding() -> Result<()> {
    let mut db = empty()?;
    let mut data = load(&db)?;
    assert!(generate(&data, p(), false)?.blocks.is_empty());
    assert!(run(&mut db, Plan(p(), Some(Map::from([(1, 1441)])))).is_err());
    let w = Period::new(1, d(), 1);
    data.plans.insert(w, Map::from([(1, 105), (2, 165)]));
    data.step = 10;
    assert_eq!(
        quotas(&data, p(), &mut vec![])?,
        Map::from([(1, 10), (2, 20)])
    );
    data.step = 15;
    data.plans.insert(p(), Map::from([(2, 75)]));
    let c = data.cats.get_mut(&2).unwrap();
    c.min = Some(30);
    c.max = Some(60);
    c.from = Some(600);
    c.to = Some(800);
    let g = generate(&data, p(), false)?;
    assert_eq!(g.blocks.len(), 2);
    assert!(g
        .blocks
        .iter()
        .all(|b| b.t >= 600 && b.t + b.n <= 800 && b.n >= 30 && b.n <= 60));
    assert_eq!(g.free, 1365);
    Ok(())
}
#[test]
fn backup_roundtrip() -> Result<()> {
    let mut db = empty()?;
    run(&mut db, Action::Task(task()))?;
    run(&mut db, SaveSeries(series()))?;
    let p = fixture().join("backup.db");
    export(&db, &p)?;
    assert!(export(&db, &p).is_err());
    let data = load(&read_copy(&p)?)?;
    assert_eq!(data.series[0].every, 2);
    assert_eq!(data.tasks[0].note, "Ação");
    Ok(())
}
#[test]
fn pages() -> Result<()> {
    let mut data = load(&empty()?)?;
    data.tasks = vec![task(); 125];
    let pages = layout(&data, p(), &[], &[])?;
    assert!(pages.len() > 5);
    assert_eq!(
        pages
            .iter()
            .flatten()
            .filter(|i| matches!(i, Item::Box(..)))
            .count(),
        125
    );
    assert!(pdf(&pages)?.len() > 5000);
    Ok(())
}
#[test]
fn compatibility_fixture() -> Result<()> {
    let isolated = fixture();
    let generated = isolated.join("ensaio.db");
    super::trial::sample(&generated, &isolated)?;
    let sample = load(&read_copy(&generated)?)?;
    assert_eq!(sample.tasks.len(), 3);
    assert_eq!(
        task_totals(&sample.checklist(Period::daily(today()))),
        (2, 4)
    );
    if let Some(dir) = std::env::var_os("ROTINA_AMOSTRAS").map(PathBuf::from) {
        let path = dir.join("referencia.db");
        let db = read_copy(&path)?;
        let data = load(&db)?;
        assert_eq!(data.tasks[0].title, "Português");
        assert_eq!(data.series[0].every, 2);
        export(&db, &isolated.join("rust.db"))?;
        let original = dir.join("local.db");
        let before = fs::read(&original)?;
        let copy = read_copy(&original)?;
        let d = load(&copy)?;
        let _ = d.projected(Period::daily(today()));
        assert_eq!(before, fs::read(&original)?);
        // Testa separadamente o fluxo de abertura normal sobre outra cópia local.
        let working = dir.join("abertura.db");
        fs::copy(&original, &working)?;
        let migrated = open(&working)?;
        let restored = load(&migrated)?;
        assert_eq!(
            migrated.query_row("PRAGMA user_version", [], |r| r.get::<_, i32>(0))?,
            7
        );
        assert!(
            format!("{restored:?}") == format!("{d:?}"),
            "Dados diferentes após migrar"
        );
        let safe = fs::read_dir(&dir)?.filter_map(|e| e.ok()).find(|e| {
            e.file_name()
                .to_string_lossy()
                .starts_with("antes-do-Rust-v")
        });
        if before[63] < 7 {
            let backup = read_copy(&safe.expect("Cópia de segurança").path())?;
            assert!(
                format!("{:?}", load(&backup)?) == format!("{d:?}"),
                "Cópia divergente"
            );
        }
    }
    Ok(())
}
