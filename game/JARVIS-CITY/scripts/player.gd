extends CharacterBody3D

@export var walk_speed: float = 4.2
@export var run_speed: float = 6.0
@export var acceleration: float = 14.0
@export var camera_sensitivity: float = 0.008
@export var min_camera_pitch: float = -0.75
@export var max_camera_pitch: float = 0.25
var gravity: float = ProjectSettings.get_setting("physics/3d/default_gravity")
var _active_camera_touch: int = -1
var _mouse_look_active := false

func _ready() -> void:
    _build_character_model()

func _make_part(parent: Node3D, mesh: Mesh, pos: Vector3, color: Color) -> void:
    var part := MeshInstance3D.new()
    part.mesh = mesh
    part.position = pos
    var material := StandardMaterial3D.new()
    material.albedo_color = color
    material.roughness = 0.78
    part.material_override = material
    parent.add_child(part)

func _build_character_model() -> void:
    var visual := $Visual
    var shirt := Color(0.08, 0.32, 0.62)
    var pants := Color(0.075, 0.09, 0.13)
    var skin := Color(0.78, 0.56, 0.39)
    var torso := BoxMesh.new()
    torso.size = Vector3(0.62, 0.78, 0.34)
    _make_part(visual, torso, Vector3(0, 1.12, 0), shirt)
    var head := SphereMesh.new()
    head.radius = 0.22
    head.height = 0.44
    _make_part(visual, head, Vector3(0, 1.72, 0), skin)
    var arm := BoxMesh.new()
    arm.size = Vector3(0.19, 0.68, 0.22)
    _make_part(visual, arm, Vector3(-0.43, 1.13, 0), shirt)
    _make_part(visual, arm, Vector3(0.43, 1.13, 0), shirt)
    var leg := BoxMesh.new()
    leg.size = Vector3(0.24, 0.72, 0.27)
    _make_part(visual, leg, Vector3(-0.17, 0.38, 0), pants)
    _make_part(visual, leg, Vector3(0.17, 0.38, 0), pants)

func _unhandled_input(event: InputEvent) -> void:
    var screen_size := get_viewport().get_visible_rect().size
    if event is InputEventScreenTouch:
        if event.pressed and event.position.x > screen_size.x * 0.48:
            _active_camera_touch = event.index
        elif not event.pressed and event.index == _active_camera_touch:
            _active_camera_touch = -1
    elif event is InputEventScreenDrag and event.index == _active_camera_touch:
        _rotate_camera(event.relative)
    elif event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_RIGHT:
        _mouse_look_active = event.pressed
    elif event is InputEventMouseMotion and _mouse_look_active:
        _rotate_camera(event.relative)

func _rotate_camera(delta_pos: Vector2) -> void:
    var pivot: Node3D = $CameraPivot
    pivot.rotation.y -= delta_pos.x * camera_sensitivity
    pivot.rotation.x = clampf(pivot.rotation.x - delta_pos.y * camera_sensitivity, min_camera_pitch, max_camera_pitch)

func _physics_process(delta: float) -> void:
    if not is_on_floor():
        velocity.y -= gravity * delta

    var input_dir := Input.get_vector("move_left", "move_right", "move_forward", "move_back")
    var camera_yaw: float = $CameraPivot.rotation.y
    var direction := Vector3(input_dir.x, 0.0, input_dir.y).rotated(Vector3.UP, camera_yaw).normalized()
    var speed := run_speed if Input.is_action_pressed("sprint") else walk_speed
    if direction.length() > 0.05:
        velocity.x = move_toward(velocity.x, direction.x * speed, acceleration * delta)
        velocity.z = move_toward(velocity.z, direction.z * speed, acceleration * delta)
        $Visual.rotation.y = lerp_angle($Visual.rotation.y, atan2(direction.x, direction.z), 9.0 * delta)
    else:
        velocity.x = move_toward(velocity.x, 0.0, acceleration * delta)
        velocity.z = move_toward(velocity.z, 0.0, acceleration * delta)
    move_and_slide()
