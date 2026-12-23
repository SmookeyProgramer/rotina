use crate::session::Session;
use anyhow::Result;
use jni::{
    objects::{JClass, JString},
    sys::jstring,
    JNIEnv,
};
use serde_json::{json, Value};
use std::{
    cell::RefCell,
    panic::{catch_unwind, AssertUnwindSafe},
    path::Path,
};

// Todo acesso ao armazenamento e à sessão é serializado pelo mesmo executor.
thread_local! {
    static APP:RefCell<Option<Session>> = const { RefCell::new(None) };
}

#[no_mangle]
pub extern "system" fn Java_br_com_rotina_android_RotinaActivity_dispatch(
    mut env: JNIEnv,
    _class: JClass,
    database: JString,
    cache: JString,
    event: JString,
    fields: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<Value> {
        let path: String = env.get_string(&database)?.into();
        let dir: String = env.get_string(&cache)?.into();
        let key: String = env.get_string(&event)?.into();
        let fields: String = env.get_string(&fields)?.into();
        let input = serde_json::from_str(&fields)?;
        APP.with(|cell| {
            let mut session = cell.borrow_mut();
            if session.is_none() {
                *session = Some(Session::open(Path::new(&path), Path::new(&dir))?)
            }
            session
                .as_mut()
                .expect("sessão inicializada")
                .event(&key, &input)
        })
    }));
    let reply = match result {
        Ok(Ok(r)) => r,
        Ok(Err(e)) => json!({"error":format!("{e:#}")}),
        Err(_) => {
            json!({"error":"Não foi possível concluir a ação. Revise os dados e tente novamente."})
        }
    };
    match env.new_string(reply.to_string()) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
