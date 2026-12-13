extends CharacterBody3D

@export var walk_speed: float = 4.2
@export var run_speed: float = 6.0
@export var acceleration: float = 14.0
var gravity: float = ProjectSettings.get_setting("physics/3d/default_gravity")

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

func _physics_process(delta: float) -> void:
    if not is_on_floor():
        velocity.y -= gravity * delta

    # Input.get_vector uses negative_x, positive_x, negative_y, positive_y.
    # Forward is -Z in the world, matching the camera's forward direction.
    var input_dir := Input.get_vector("move_left", "move_right", "move_forward", "move_back")
    var direction := Vector3(input_dir.x, 0.0, input_dir.y).normalized()
    var speed := run_speed if Input.is_action_pressed("sprint") else walk_speed
    if direction.length() > 0.05:
        velocity.x = move_toward(velocity.x, direction.x * speed, acceleration * delta)
        velocity.z = move_toward(velocity.z, direction.z * speed, acceleration * delta)
        $Visual.rotation.y = lerp_angle($Visual.rotation.y, atan2(direction.x, direction.z), 9.0 * delta)
    else:
        velocity.x = move_toward(velocity.x, 0.0, acceleration * delta)
        velocity.z = move_toward(velocity.z, 0.0, acceleration * delta)
    move_and_slide()
