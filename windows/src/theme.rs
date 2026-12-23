use eframe::egui::*;
use std::{path::PathBuf, sync::Arc};
pub const BLACK: Color32 = Color32::from_rgb(15, 15, 16);
pub const RAIL: Color32 = Color32::from_rgb(20, 20, 21);
pub const PANEL: Color32 = Color32::from_rgb(27, 27, 28);
pub const EDGE: Color32 = Color32::from_rgb(55, 54, 54);
pub const ASH: Color32 = Color32::from_rgb(183, 179, 171);
pub const IVORY: Color32 = Color32::from_rgb(244, 239, 227);
pub const GOLD: Color32 = Color32::from_rgb(213, 181, 124);
pub const BRONZE: Color32 = Color32::from_rgb(54, 46, 34);
pub const RED: Color32 = Color32::from_rgb(241, 151, 141);

pub fn serif(size: f32) -> FontId {
    FontId::new(size, FontFamily::Name("Clássica".into()))
}
pub fn caption(label: &str) -> RichText {
    RichText::new(label.to_uppercase())
        .size(11.)
        .extra_letter_spacing(1.5)
        .color(ASH)
}
pub fn install(ctx: &Context) {
    let dir = PathBuf::from(std::env::var_os("SystemRoot").unwrap_or_default()).join("Fonts");
    let mut defs = FontDefinitions::default();
    let mut heading = defs.families[&FontFamily::Proportional].clone();
    for (file, faces) in [
        ("georgia.ttf", &mut heading),
        (
            "segoeui.ttf",
            defs.families.get_mut(&FontFamily::Proportional).unwrap(),
        ),
    ] {
        if let Ok(bytes) = std::fs::read(dir.join(file)) {
            defs.font_data
                .insert(file.to_owned(), Arc::new(FontData::from_owned(bytes)));
            faces.insert(0, file.into());
        }
    }
    defs.families.insert(serif(20.).family, heading);
    ctx.set_fonts(defs);
    ctx.set_theme(Theme::Dark);
    ctx.all_styles_mut(|s| {
        s.spacing.item_spacing = vec2(9., 8.);
        s.spacing.button_padding = vec2(12., 7.);
        s.spacing.interact_size.y = 32.;
        s.spacing.icon_width = 17.;
        s.spacing.icon_spacing = 6.;
        s.spacing.window_margin = Margin::same(20);
        for (t, size) in [
            (TextStyle::Body, 15.),
            (TextStyle::Button, 14.),
            (TextStyle::Small, 13.),
        ] {
            s.text_styles.insert(t, FontId::proportional(size));
        }
        s.text_styles.insert(TextStyle::Heading, serif(22.));
        let v = &mut s.visuals;
        *v = Visuals::dark();
        v.panel_fill = PANEL;
        v.window_fill = PANEL;
        v.window_stroke = Stroke::new(1_f32, EDGE);
        v.faint_bg_color = Color32::from_gray(33);
        v.extreme_bg_color = BLACK;
        v.hyperlink_color = GOLD;
        v.warn_fg_color = GOLD;
        v.error_fg_color = RED;
        v.selection.bg_fill = Color32::from_rgb(94, 73, 41);
        v.selection.stroke = Stroke::new(1.5_f32, GOLD);
        v.window_corner_radius = CornerRadius::same(12);
        v.menu_corner_radius = CornerRadius::same(8);
        let w = &mut v.widgets;
        for (state, bg, border, fg) in [
            (&mut w.noninteractive, PANEL, EDGE, IVORY),
            (
                &mut w.inactive,
                Color32::from_gray(39),
                Color32::from_gray(62),
                IVORY,
            ),
            (&mut w.hovered, BRONZE, GOLD, IVORY),
            (&mut w.active, BRONZE, GOLD, GOLD),
            (&mut w.open, BRONZE, GOLD, GOLD),
        ] {
            state.fg_stroke = Stroke::new(1.4_f32, fg);
            state.weak_bg_fill = bg;
            state.bg_fill = bg;
            state.bg_stroke = Stroke::new(1_f32, border);
            state.corner_radius = CornerRadius::same(6);
            state.expansion = 0.;
        }
    });
}

pub fn hourglass(ui: &mut Ui) {
    let (r, _) = ui.allocate_exact_size(vec2(36., 42.), Sense::hover());
    let center = r.center();
    let p = ui.painter();
    let pen = Stroke::new(1.65_f32, GOLD);
    for sy in [1., -1.] {
        let q = |x: f32, y: f32| center + vec2(x, y * sy);
        p.line_segment([q(-12., 16.), q(12., 16.)], pen);
        p.line_segment([q(-10., 13.), q(10., 13.)], Stroke::new(1_f32, GOLD));
        p.add(Shape::line(
            vec![
                q(-9., 13.),
                q(-9., 10.),
                q(-8., 7.),
                q(-1., 1.),
                q(-1., -1.),
            ],
            pen,
        ));
        p.add(Shape::line(
            vec![q(9., 13.), q(9., 10.), q(8., 7.), q(1., 1.), q(1., -1.)],
            pen,
        ));
    }
    for (y, apex, w) in [(-8., -3., 5.), (11., 6., 7.)] {
        p.add(Shape::convex_polygon(
            vec![
                center + vec2(-w, y),
                center + vec2(w, y),
                center + vec2(0., apex),
            ],
            GOLD,
            Stroke::NONE,
        ));
    }
    p.circle_filled(center + vec2(0., 3.5), 0.9, GOLD);
}
pub fn emblem() -> IconData {
    let mut rgba = Vec::with_capacity(64 * 64 * 4);
    for y in 0..64_i32 {
        for x in 0..64_i32 {
            let dx = (x - 32).abs();
            let dy = (y - 32).abs();
            let mark = (dx <= 18 && (21..=23).contains(&dy))
                || (dx <= 13 && (17..=19).contains(&dy))
                || ((dx - dy.min(12)).abs() <= 1 && dy <= 17)
                || (y <= 26 && y >= 21 && dx <= dy - 4)
                || (y >= 40 && y <= 47 && dx <= dy - 7)
                || (dx == 0 && y > 32 && y < 40);
            rgba.extend_from_slice(
                &if (dx - 20).max(0).pow(2) + (dy - 20).max(0).pow(2) > 144 {
                    Color32::TRANSPARENT
                } else if mark {
                    GOLD
                } else {
                    BLACK
                }
                .to_array(),
            );
        }
    }
    IconData {
        rgba,
        width: 64,
        height: 64,
    }
}
