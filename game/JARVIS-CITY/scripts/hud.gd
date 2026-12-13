extends CanvasLayer

func _ready() -> void:
    var root := Control.new()
    root.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
    root.mouse_filter = Control.MOUSE_FILTER_IGNORE
    add_child(root)
    var title := Label.new()
    title.text = "JARVIS CITY  •  ALPHA"
    title.position = Vector2(18, 14)
    title.add_theme_font_size_override("font_size", 20)
    title.add_theme_color_override("font_color", Color(0.55, 0.88, 1.0))
    root.add_child(title)
    var note := Label.new()
    note.text = "ЛЕВАЯ СТОРОНА — ДВИЖЕНИЕ  |  ПРАВАЯ — ПОВОРОТ КАМЕРЫ"
    note.position = Vector2(18, 42)
    note.add_theme_font_size_override("font_size", 12)
    note.add_theme_color_override("font_color", Color(0.82, 0.88, 0.92))
    root.add_child(note)
    _make_hold_button(root, "▲", Vector2(88, -170), "move_forward", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "▼", Vector2(88, -62), "move_back", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "◀", Vector2(18, -116), "move_left", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "▶", Vector2(158, -116), "move_right", Control.PRESET_BOTTOM_LEFT)
    _make_hold_button(root, "БЕГ", Vector2(-126, -94), "sprint", Control.PRESET_BOTTOM_RIGHT)

func _make_hold_button(parent: Control, caption: String, offset: Vector2, action: String, preset) -> void:
    var button := Button.new()
    button.text = caption
    button.custom_minimum_size = Vector2(62, 58)
    button.position = offset
    button.set_anchors_preset(preset)
    button.modulate = Color(0.72, 0.9, 1.0, 0.82)
    button.button_down.connect(func(): Input.action_press(action))
    button.button_up.connect(func(): Input.action_release(action))
    parent.add_child(button)
