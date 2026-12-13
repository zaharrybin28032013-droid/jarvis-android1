extends CanvasLayer

func _ready() -> void:
    var root := Control.new()
    root.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
    root.mouse_filter = Control.MOUSE_FILTER_IGNORE
    add_child(root)

    var title := Label.new()
    title.text = "IRON HERO  •  JARVIS CITY"
    title.position = Vector2(18, 14)
    title.add_theme_font_size_override("font_size", 20)
    title.add_theme_color_override("font_color", Color(1.0, 0.68, 0.22))
    root.add_child(title)

    var note := Label.new()
    note.text = "СЛЕВА — ДВИЖЕНИЕ  |  СПРАВА — КАМЕРА"
    note.position = Vector2(18, 42)
    note.add_theme_font_size_override("font_size", 12)
    note.add_theme_color_override("font_color", Color(0.82, 0.9, 1.0))
    root.add_child(note)

    var stats := Label.new()
    stats.name = "CityStats"
    stats.position = Vector2(18, 66)
    stats.add_theme_font_size_override("font_size", 18)
    stats.add_theme_color_override("font_color", Color(0.45, 1.0, 0.62))
    root.add_child(stats)
    var world := get_parent()
    var update_stats := func():
        stats.text = "$%d    РОЗЫСК: %s" % [int(world.get("money")), "★".repeat(int(world.get("wanted_level"))) + "☆".repeat(5 - int(world.get("wanted_level")))]
    update_stats.call()
    var stats_timer := Timer.new()
    stats_timer.wait_time = 0.25
    stats_timer.timeout.connect(update_stats)
    stats_timer.autostart = true
    root.add_child(stats_timer)

    _make_hold_button(root, "▲", Vector2(88, -170), "move_forward", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "▼", Vector2(88, -62), "move_back", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "◀", Vector2(18, -116), "move_left", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "▶", Vector2(158, -116), "move_right", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "БЕГ", Vector2(-126, -94), "sprint", Control.PRESET_BOTTOM_RIGHT)
    _make_hold_button(root, "УДАР", Vector2(-205, -94), "punch", Control.PRESET_BOTTOM_RIGHT)
    _make_hold_button(root, "ВВЕРХ", Vector2(-126, -170), "fly_up", Control.PRESET_BOTTOM_RIGHT)
    _make_hold_button(root, "ВНИЗ", Vector2(-126, -34), "fly_down", Control.PRESET_BOTTOM_RIGHT)

    var flight := Button.new()
    flight.text = "ПОЛЁТ: ВЫКЛ"
    flight.toggle_mode = true
    flight.custom_minimum_size = Vector2(142, 54)
    flight.position = Vector2(-166, 18)
    flight.set_anchors_preset(Control.PRESET_TOP_RIGHT)
    flight.add_theme_font_size_override("font_size", 15)
    flight.modulate = Color(1.0, 0.72, 0.3, 0.95)
    var player: CharacterBody3D = get_parent().get_node("Player")
    flight.toggled.connect(func(enabled: bool):
        player.set_flying(enabled)
        flight.text = "ПОЛЁТ: ВКЛ" if enabled else "ПОЛЁТ: ВЫКЛ"
    )
    root.add_child(flight)

func _make_hold_button(parent: Control, caption: String, offset: Vector2, action: String, preset) -> void:
    var button := Button.new()
    button.text = caption
    button.custom_minimum_size = Vector2(62, 58)
    button.position = offset
    button.set_anchors_preset(preset)
    button.modulate = Color(0.82, 0.9, 1.0, 0.88)
    button.button_down.connect(func(): Input.action_press(action))
    button.button_up.connect(func(): Input.action_release(action))
    parent.add_child(button)
