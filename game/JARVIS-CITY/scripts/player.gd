extends CharacterBody3D

@export var walk_speed: float = 4.2
@export var run_speed: float = 6.0
@export var acceleration: float = 14.0
var gravity: float = ProjectSettings.get_setting("physics/3d/default_gravity")

func _physics_process(delta: float) -> void:
    if not is_on_floor():
        velocity.y -= gravity * delta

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
