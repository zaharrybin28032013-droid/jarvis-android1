extends CanvasLayer

class VirtualJoystick extends Control:
    signal changed(value: Vector2)
    var knob := Vector2.ZERO
    var active_touch := -1
    var radius := 68.0

    func _ready() -> void:
        mouse_filter = Control.MOUSE_FILTER_STOP
        custom_minimum_size = Vector2(160, 160)
        queue_redraw()

    func _draw() -> void:
        var center := size * 0.5
        draw_circle(center, radius + 8.0, Color(0.06, 0.12, 0.2, 0.42))
        draw_arc(center, radius, 0.0, TAU, 64, Color(0.55, 0.78, 1.0, 0.72), 3.0)
        draw_circle(center + knob, 29.0, Color(0.3, 0.68, 1.0, 0.78))
        draw_arc(center + knob, 29.0, 0.0, TAU, 48, Color(0.82, 0.94, 1.0, 0.9), 2.0)

    func _input(event: InputEvent) -> void:
        # Read screen touches directly: on Android GUI touch coordinates can be
        # transformed by the viewport, so convert the global point ourselves.
        if event is InputEventScreenTouch:
            if event.pressed and active_touch == -1 and get_global_rect().has_point(event.position):
                active_touch = event.index
                _set_knob(event.position - global_position)
                get_viewport().set_input_as_handled()
            elif not event.pressed and event.index == active_touch:
                active_touch = -1
                knob = Vector2.ZERO
                changed.emit(Vector2.ZERO)
                queue_redraw()
                get_viewport().set_input_as_handled()
        elif event is InputEventScreenDrag and event.index == active_touch:
            _set_knob(event.position - global_position)
            get_viewport().set_input_as_handled()
        elif event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT:
            if event.pressed and get_global_rect().has_point(event.position):
                active_touch = -2
                _set_knob(event.position - global_position)
            elif not event.pressed and active_touch == -2:
                active_touch = -1
                knob = Vector2.ZERO
                changed.emit(Vector2.ZERO)
                queue_redraw()
        elif event is InputEventMouseMotion and active_touch == -2:
            _set_knob(event.position - global_position)

    func _set_knob(point: Vector2) -> void:
        var offset := point - size * 0.5
        knob = offset.limit_length(radius)
        changed.emit(Vector2(knob.x / radius, -knob.y / radius))
        queue_redraw()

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

    var joystick := VirtualJoystick.new()
    joystick.name = "MovementJoystick"
    joystick.set_anchors_preset(Control.PRESET_BOTTOM_LEFT)
    joystick.position = Vector2(24, -190)
    joystick.size = Vector2(160, 160)
    joystick.focus_mode = Control.FOCUS_NONE
    joystick.changed.connect(_apply_joystick)
    root.add_child(joystick)
    _make_hold_button(root, "БЕГ", Vector2(-126, -94), "sprint", Control.PRESET_BOTTOM_RIGHT)
    _make_hold_button(root, "УДАР", Vector2(-205, -94), "punch", Control.PRESET_BOTTOM_RIGHT)
    _make_hold_button(root, "ВВЕРХ", Vector2(-126, -170), "fly_up", Control.PRESET_BOTTOM_RIGHT)
    _make_hold_button(root, "ВНИЗ", Vector2(-126, -34), "fly_down", Control.PRESET_BOTTOM_RIGHT)

    var flight := Button.new()
    flight.text = "ПОЛЁТ: ВЫКЛ"
    flight.toggle_mode = true
    flight.custom_minimum_size = Vector2(142, 54)
    flight.set_anchors_preset(Control.PRESET_TOP_RIGHT)
    flight.position = Vector2(-166, 18)
    flight.size = Vector2(142, 54)
    flight.focus_mode = Control.FOCUS_NONE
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
    button.set_anchors_preset(preset)
    button.position = offset
    button.size = Vector2(62, 58)
    button.focus_mode = Control.FOCUS_NONE
    button.modulate = Color(0.82, 0.9, 1.0, 0.88)
    button.button_down.connect(func(): Input.action_press(action))
    button.button_up.connect(func(): Input.action_release(action))
    parent.add_child(button)

func _apply_joystick(value: Vector2) -> void:
    _set_move_action("move_left", value.x < -0.22)
    _set_move_action("move_right", value.x > 0.22)
    _set_move_action("move_forward", value.y > 0.22)
    _set_move_action("move_back", value.y < -0.22)

func _set_move_action(action: String, pressed: bool) -> void:
    if pressed:
        if not Input.is_action_pressed(action):
            Input.action_press(action)
    elif Input.is_action_pressed(action):
        Input.action_release(action)
