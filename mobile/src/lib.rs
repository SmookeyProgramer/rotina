mod android;
#[path = "../../windows/src/db.rs"]
mod db;
#[cfg(test)]
mod flows;
#[path = "../../windows/src/form.rs"]
mod form;
#[path = "../../windows/src/generate.rs"]
mod generate;
#[path = "../../windows/src/model.rs"]
mod model;
#[path = "../../windows/src/paper.rs"]
mod paper;
mod session;
#[cfg(test)]
#[path = "../../windows/src/tests.rs"]
mod tests;
#[cfg(test)]
#[path = "../../windows/src/trial.rs"]
mod trial;
mod ui;
mod view;
#[path = "../../windows/src/zones.rs"]
mod zones;
