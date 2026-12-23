use crate::model::{date, day, month, today, Period};
use crate::session::Session;
use anyhow::Result;
use serde_json::json;
use std::sync::atomic::{AtomicUsize, Ordering};

fn exercise(run: impl FnOnce(&mut Session, &std::path::Path) -> Result<()>) -> Result<()> {
    static NEXT: AtomicUsize = AtomicUsize::new(0);
    let root = std::env::temp_dir().join(format!(
        "rotina-android-{}-{}",
        chrono::Local::now().timestamp_micros(),
        NEXT.fetch_add(1, Ordering::Relaxed)
    ));
    let cache = root.join("cache");
    std::fs::create_dir_all(root.join("data"))?;
    crate::trial::categories(&crate::db::open(&root.join("data/rotina.db"))?)?;
    let mut app = Session::open(&root.join("data/rotina.db"), &cache)?;
    let result = run(&mut app, &cache);
    drop(app);
    std::fs::remove_dir_all(root)?;
    result
}

#[test]
fn quotas_generation_and_checklist_are_independent() -> Result<()> {
    exercise(|s, _| {
        s.event("tab:1", &json!({}))?;
        let quotas = json!({"q1":"8:00","q2":"1:30","use1":true,"use2":true});
        let m = s.event("measure", &quotas)?;
        assert_eq!(m["sum"], 570);
        assert_eq!(m["valid"], true);
        assert_eq!(s.event("measure", &json!({"q1":"25:00"}))?["valid"], false);
        assert!(s.event("plan", &json!({"q1":"25:00"})).is_err());
        s.event("plan", &quotas)?;
        s.event("tab:2", &json!({}))?;
        s.event("newtask:2", &json!({}))?;
        s.event(
            "save",
            &json!({"name":"Leitura","duration":"45","note":"Texto","icon":3,"cat":2}),
        )?;
        assert!(s.data.blocks.is_empty());
        let id = s.data.tasks[0].id;
        s.event(&format!("tick:{id}"), &json!({}))?;
        s.event("tab:6", &json!({}))?;
        for reset in [false, true] {
            s.event("simulate", &json!({"zero":reset}))?;
            assert!(s.event("apply", &json!({}))?["confirm"].is_string());
            s.event("confirm", &json!({}))?;
            assert!(!s.data.blocks.is_empty());
            assert_eq!(s.data.tasks.len(), 1);
            assert!(s.data.tasks[0].done);
            assert_eq!(s.data.plans[&s.period()][&2], 90);
        }
        s.event("tab:2", &json!({}))?;
        s.event("next", &json!({}))?;
        s.event("newtask:0", &json!({}))?;
        s.event("save", &json!({"name":"Avulsa","cat":0}))?;
        s.event("prev", &json!({}))?;
        assert!(s.event("clear", &json!({}))?["confirm"].is_string());
        assert_eq!(s.data.tasks.len(), 2);
        s.event("confirm", &json!({}))?;
        assert_eq!(s.data.tasks[0].title, "Avulsa");
        assert_eq!(s.data.tasks.len(), 1);
        assert!(!s.data.blocks.is_empty());
        assert_eq!(s.data.plans[&s.period()][&1], 480);
        Ok(())
    })
}
#[test]
fn recurring_tasks_and_multiple_fixed_times() -> Result<()> {
    exercise(|s, _| {
        let start = chrono::NaiveDate::from_ymd_opt(2030, 1, 7).unwrap();
        s.event(&format!("date:{}", date(start)), &json!({}))?;
        s.event("tab:2", &json!({}))?;
        s.event("newtask:0", &json!({}))?;
        let page=s.event("save",&json!({"name":"Leitura","frequency":3,"since":date(start),"interval":"1","times":"2","w0":true,"w2":true,"w4":true}))?.to_string();
        assert!(page.contains("6x por semana"));
        let id = s.data.tasks[0].id;
        let page = s
            .event(&format!("plus:{id}:{}", date(start)), &json!({}))?
            .to_string();
        assert!(page.contains("1 de 2"));
        let page = s.event("period:1", &json!({}))?.to_string();
        assert!(page.contains("1 de 6"));
        s.event(&format!("minus:{id}:{}", date(start)), &json!({}))?;
        s.event("tab:3", &json!({}))?;
        s.event("newseries", &json!({}))?;
        let fields = json!({"name":"Ensaio","date":date(start),"times":"2","extra":"16:00","start":"08:00","end":"08:30","duration":"1","unit":1,"w0":true,"w1":true,"w2":true,"w3":true});
        assert!(s.event("save", &fields)?["confirm"]
            .as_str()
            .unwrap()
            .contains("8x por semana"));
        s.event("confirm", &json!({}))?;
        assert_eq!(s.data.projected(s.period()).len(), 8);
        let sheet = s.event("tab:7", &json!({}))?.to_string();
        assert_eq!(sheet.matches("Ensaio").count(), 8);
        assert_eq!(sheet.matches("Leitura").count(), 3);
        Ok(())
    })
}
#[test]
fn flexible_commitment_shares_daily_progress() -> Result<()> {
    exercise(|s, _| {
        let start = day(today(), 2);
        s.event(&format!("date:{}", date(start)), &json!({}))?;
        s.event("tab:3", &json!({}))?;
        s.event("newseries", &json!({}))?;
        let fields = json!({"name":"Conferência","date":date(start),"flexible":true,"times":"2","unit":0,"duration":"1"});
        let page = s.event("save", &fields)?.to_string();
        assert!(page.contains("Sem horário"));
        let id = s.data.series[0].id;
        assert!(s
            .event("tab:0", &json!({}))?
            .to_string()
            .contains("Conferência"));
        s.event(&format!("fixed_plus:{id}:{}", date(start)), &json!({}))?;
        assert!(s.event("tab:2", &json!({}))?.to_string().contains("1 de 2"));
        let sheet = s.event("tab:7", &json!({}))?.to_string();
        assert!(sheet.contains("Fixo sem horário") && sheet.contains("1 de 2"));
        assert_eq!(sheet.matches("Conferência").count(), 1);
        Ok(())
    })
}
#[test]
fn interval_exception_and_print_protections() -> Result<()> {
    exercise(|s, cache| {
        let base = day(today(), 2);
        let last = month(base, 4);
        s.event("tab:3", &json!({}))?;
        s.event("newseries", &json!({}))?;
        let v = json!({"name":"Encontro","date":date(base),"until":date(last),"cat":1,
            "start":"10:00","end":"11:00","unit":2,"duration":"2","cancel":true,"exdate":date(month(base,2))});
        s.event("except", &v)?;
        s.event("save", &v)?;
        for (day, count) in [
            (base, 1),
            (month(base, 1), 0),
            (month(base, 2), 0),
            (last, 1),
            (month(base, 6), 0),
        ] {
            s.event(&format!("date:{}", date(day)), &json!({}))?;
            let print = s.event("tab:7", &json!({}))?.to_string();
            assert_eq!(print.matches("Encontro").count(), count);
            let out = s.event("pdf", &json!({}))?;
            let bytes = std::fs::read(cache.join(out["name"].as_str().unwrap()))?;
            assert_eq!(
                String::from_utf8(bytes)?
                    .matches("456E636F6E74726F")
                    .count(),
                count
            );
        }
        s.event(&format!("date:{}", date(base)), &json!({}))?;
        s.event("review", &json!({}))?;
        assert!(s.event("omit:0", &json!({})).is_err());
        assert!(s.event("apply_print", &json!({"start0":"09:00"})).is_err());
        Ok(())
    })
}
#[test]
fn weekly_and_daily_exports_and_restore() -> Result<()> {
    exercise(|s, cache| {
        s.event("tab:1", &json!({}))?;
        s.event("period:1", &json!({}))?;
        s.event("plan", &json!({"q2":"6:00"}))?;
        s.event("tab:2", &json!({}))?;
        s.event("newtask:0", &json!({}))?;
        s.event(
            "save",
            &json!({"name":"Avulsa","note":"Comprovante","cat":0,"icon":2}),
        )?;
        let weekly = s.event("tab:7", &json!({}))?.to_string();
        assert_eq!(weekly.matches("Avulsa").count(), 1);
        assert!(weekly.contains("[!]") && weekly.contains("Comprovante") && weekly.contains("6h"));
        let output = s.event("pdf", &json!({}))?;
        let pdf = std::fs::read_to_string(cache.join(output["name"].as_str().unwrap()))?;
        assert_eq!(pdf.matches("4176756C7361").count(), 1);
        let daily = s.event("period:0", &json!({}))?.to_string();
        assert!(!daily.contains("Avulsa"));
        s.event("next", &json!({}))?;
        let selected = s.date;
        assert!(s.event("print_today", &json!({}))?["name"]
            .as_str()
            .unwrap()
            .contains(&today().to_string()));
        assert_eq!(s.date, selected);
        let copy = s.event("backup", &json!({}))?;
        std::fs::copy(
            cache.join(copy["name"].as_str().unwrap()),
            cache.join("entrada.db"),
        )?;
        s.event("notes", &json!({"notes":"Após backup"}))?;
        let result = s.event("preview", &json!({}))?;
        assert!(result["confirm"].is_string() && s.data.notes.contains_key(&selected));
        s.event("confirm", &json!({}))?;
        assert!(!s.data.notes.contains_key(&selected));
        assert_eq!(s.data.tasks.len(), 1);
        Ok(())
    })
}
#[test]
fn android_legacy_schema_with_locale_metadata() -> Result<()> {
    let root = std::env::temp_dir().join(format!(
        "rotina-v2-{}",
        chrono::Local::now().timestamp_micros()
    ));
    std::fs::create_dir(&root)?;
    let file = root.join("rotina.db");
    {
        let mut db = rusqlite::Connection::open(&file)?;
        crate::db::migrate(&mut db, 2)?;
        crate::trial::categories(&db)?;
        db.execute_batch("CREATE TABLE android_metadata (locale TEXT);INSERT INTO android_metadata VALUES ('pt_BR');")?;
        db.execute(
            "INSERT INTO anotacoes VALUES(?,?)",
            rusqlite::params![today(), "Histórico"],
        )?;
    }
    let mut app = Session::open(&file, &root.join("cache"))?;
    assert_eq!(app.data.notes[&today()], "Histórico");
    assert!(std::fs::read_dir(&root)?.flatten().any(|f| f
        .file_name()
        .to_string_lossy()
        .starts_with("antes-do-Rust-v2-")));
    assert!(app.data.cats.is_empty());
    app.event("newcat", &json!({}))?;
    app.event("save", &json!({"name":"Pessoal","color":"#147466"}))?;
    app.event("new", &json!({}))?;
    app.event(
        "save",
        &json!({"name":"Teste","cat":0,"date":date(today()),"start":"08:00","end":"09:00"}),
    )?;
    assert_eq!(app.data.projected(Period::daily(today())).len(), 1);
    drop(app);
    std::fs::remove_dir_all(root)?;
    Ok(())
}
#[test]
fn optional_plan_and_rest_days() -> Result<()> {
    exercise(|s, _| {
        s.event("tab:1", &json!({}))?;
        s.event("period:1", &json!({}))?;
        let week = s.period();
        let values =
            json!({"q1":"60:00","q2":"50:00","use1":false,"use2":true,"day5":false,"day6":false});
        let m = s.event("measure", &values)?;
        assert_eq!(m["sum"], 3000);
        assert!(m["measure"]["q1"][1]
            .as_str()
            .unwrap()
            .contains("12h por dia"));
        s.event("plan", &values)?;
        s.event("tab:6", &json!({}))?;
        s.event("simulate", &json!({}))?;
        let g = s.proposal.as_ref().unwrap();
        assert!(g
            .blocks
            .iter()
            .all(|b| b.cat == 2 && b.d < day(week.start, 5)));
        assert_eq!(g.blocks.iter().map(|b| b.n).sum::<i32>(), 3000);
        s.event("back", &json!({}))?;
        s.event("simple", &json!({}))?;
        assert!(s.proposal.as_ref().unwrap().blocks.is_empty());
        s.event("back", &json!({}))?;
        s.event("tab:1", &json!({}))?;
        s.event("next", &json!({}))?;
        s.event("copy", &json!({"source":date(week.start)}))?;
        assert_eq!(s.copied.as_ref().unwrap().1, s.data.options(week));
        Ok(())
    })
}
#[test]
fn home() -> Result<()> {
    let root = std::env::temp_dir().join(format!(
        "rotina-views-{}",
        chrono::Local::now().timestamp_micros()
    ));
    let mut app = Session::open(&root.join("data/rotina.db"), &root.join("cache"))?;
    assert!(app.data.cats.is_empty());
    for t in 0..=8 {
        let view = app.event(&format!("tab:{t}"), &json!({}))?;
        assert!(!view["items"].as_array().unwrap().is_empty());
    }
    app.event("tab:2", &json!({}))?;
    app.event("newtask:0", &json!({}))?;
    app.event("save", &json!({"name":"Tarefa sem categoria","cat":0}))?;
    assert_eq!(app.data.tasks[0].cat, 0);
    app.event("tab:6", &json!({}))?;
    assert!(app
        .event("simple", &json!({}))?
        .to_string()
        .contains("Tarefa sem categoria"));
    app.event("back", &json!({}))?;
    app.event("tab:5", &json!({}))?;
    app.event("newcat", &json!({}))?;
    app.event("save", &json!({"name":"Minha categoria","color":"#123456"}))?;
    assert_eq!(app.data.cats.len(), 1);
    assert_eq!(app.data.cats[&1].name, "Minha categoria");
    drop(app);
    std::fs::remove_dir_all(root)?;
    Ok(())
}
