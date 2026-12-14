extends CharacterBody3D

@export var walk_speed: float = 4.5
@export var run_speed: float = 6.5
@export var flight_speed: float = 12.0
@export var acceleration: float = 16.0
@export var camera_sensitivity: float = 0.008
@export var min_camera_pitch: float = -0.75
@export var max_camera_pitch: float = 0.25

var gravity: float = ProjectSettings.get_setting("physics/3d/default_gravity")
var _active_camera_touch: int = -1
var _mouse_look_active := false
var _flying := false
var _anim_time := 0.0
var _left_arm: Node3D
var _right_arm: Node3D
var _left_leg: Node3D
var _right_leg: Node3D
var _torso: Node3D
var _reactor: MeshInstance3D
var _reactor_material: StandardMaterial3D
var _punch_timer := 0.0
var _armor_texture: NoiseTexture2D
var _footstep_audio: AudioStreamPlayer
var _punch_audio: AudioStreamPlayer
var _flight_audio: AudioStreamPlayer
var _footstep_timer := 0.0

func _ready() -> void:
    # Explicitly activate and aim the third-person camera on Android as well as desktop.
    var game_camera: Camera3D = $CameraPivot/Camera3D
    game_camera.position = Vector3(0.0, 2.0, 7.5)
    game_camera.look_at(global_position + Vector3(0.0, 1.0, -16.0), Vector3.UP)
    game_camera.far = 1200.0
    game_camera.make_current()
    InputMap.add_action("fly_up")
    InputMap.add_action("fly_down")
    InputMap.add_action("punch")
    var armor_noise := FastNoiseLite.new()
    armor_noise.noise_type = FastNoiseLite.TYPE_SIMPLEX
    armor_noise.frequency = 0.09
    armor_noise.fractal_octaves = 2
    _armor_texture = NoiseTexture2D.new()
    _armor_texture.width = 64
    _armor_texture.height = 64
    _armor_texture.seamless = true
    _armor_texture.generate_mipmaps = true
    _armor_texture.noise = armor_noise
    var armor_ramp := Gradient.new()
    armor_ramp.colors = PackedColorArray([Color(0.76, 0.76, 0.76), Color(1.0, 1.0, 1.0)])
    var armor_ramp_texture := GradientTexture1D.new()
    armor_ramp_texture.gradient = armor_ramp
    _armor_texture.color_ramp = armor_ramp_texture
    _setup_game_audio()
    _build_armor_model()


func _make_sound(sample_count: int, frequency: float, volume: float, decay: float, noise_mix: float = 0.0, looped: bool = false) -> AudioStreamWAV:
    var wav := AudioStreamWAV.new()
    wav.format = AudioStreamWAV.FORMAT_16_BITS
    wav.mix_rate = 22050
    wav.stereo = false
    var bytes := PackedByteArray()
    bytes.resize(sample_count * 2)
    var phase := 0.0
    var rng := RandomNumberGenerator.new()
    rng.seed = 73421 + sample_count
    for i in range(sample_count):
        var t := float(i) / float(sample_count)
        var envelope := exp(-t * decay)
        var freq := frequency * (1.0 - t * 0.55)
        phase += TAU * freq / 22050.0
        var tone := sin(phase)
        var noise := rng.randf_range(-1.0, 1.0)
        var sample := clampf((tone * (1.0 - noise_mix) + noise * noise_mix) * envelope * volume, -1.0, 1.0)
        bytes.encode_s16(i * 2, int(sample * 32767.0))
    wav.data = bytes
    if looped:
        wav.loop_mode = AudioStreamWAV.LOOP_FORWARD
        wav.loop_begin = 0
        wav.loop_end = sample_count
    return wav

func _setup_game_audio() -> void:
    _footstep_audio = AudioStreamPlayer.new()
    _footstep_audio.stream = _make_sound(3307, 92.0, 0.42, 13.0, 0.68)
    _footstep_audio.volume_db = -8.0
    add_child(_footstep_audio)
    _punch_audio = AudioStreamPlayer.new()
    _punch_audio.stream = _make_sound(5512, 145.0, 0.72, 8.0, 0.78)
    _punch_audio.volume_db = -3.0
    add_child(_punch_audio)
    _flight_audio = AudioStreamPlayer.new()
    _flight_audio.stream = _make_sound(11025, 68.0, 0.16, 0.0, 0.12, true)
    _flight_audio.volume_db = -12.0
    add_child(_flight_audio)

func set_flying(enabled: bool) -> void:
    _flying = enabled
    if _flying:
        velocity.y = 0.0
        if not _flight_audio.playing:
            _flight_audio.play()
    else:
        _flight_audio.stop()

func _part(parent: Node3D, mesh: Mesh, pos: Vector3, color: Color, emissive: bool = false) -> MeshInstance3D:
    var node := MeshInstance3D.new()
    node.mesh = mesh
    node.position = pos
    var material := StandardMaterial3D.new()
    material.albedo_color = color
    material.albedo_texture = _armor_texture
    material.metallic = 0.42
    material.roughness = 0.48
    if emissive:
        material.emission_enabled = true
        material.emission = color
        material.emission_energy_multiplier = 2.2
    node.material_override = material
    parent.add_child(node)
    return node

func _box(size: Vector3, color: Color) -> BoxMesh:
    var mesh := BoxMesh.new()
    mesh.size = size
    return mesh

func _build_armor_model() -> void:
    var visual: Node3D = $Visual
    var red := Color(0.55, 0.025, 0.035)
    var red_light := Color(0.78, 0.055, 0.045)
    var gold := Color(0.95, 0.62, 0.12)
    var dark := Color(0.075, 0.09, 0.12)
    var reactor_blue := Color(0.18, 0.82, 1.0)

    _torso = Node3D.new()
    visual.add_child(_torso)
    _part(_torso, _box(Vector3(0.72, 0.82, 0.38), red), Vector3(0, 1.12, 0), red)
    _part(_torso, _box(Vector3(0.76, 0.16, 0.42), gold), Vector3(0, 1.53, 0), gold)
    _part(_torso, _box(Vector3(0.5, 0.18, 0.4), red_light), Vector3(0, 0.7, 0), red_light)
    _part(_torso, _box(Vector3(0.82, 0.18, 0.43), gold), Vector3(0, 0.93, 0), gold)
    _part(_torso, _box(Vector3(0.18, 0.68, 0.12), gold), Vector3(-0.31, 1.15, 0.19), gold)
    _part(_torso, _box(Vector3(0.18, 0.68, 0.12), gold), Vector3(0.31, 1.15, 0.19), gold)

    var helmet := SphereMesh.new()
    helmet.radius = 0.25
    helmet.height = 0.5
    _part(visual, helmet, Vector3(0, 1.78, 0), gold)
    _part(visual, _box(Vector3(0.34, 0.13, 0.12), red), Vector3(0, 1.78, 0.205), red)
    _part(visual, _box(Vector3(0.29, 0.045, 0.035), reactor_blue), Vector3(0, 1.82, 0.27), reactor_blue, true)

    var reactor := SphereMesh.new()
    reactor.radius = 0.14
    reactor.height = 0.28
    _reactor = _part(_torso, reactor, Vector3(0, 1.22, 0.215), reactor_blue, true)
    _reactor_material = _reactor.material_override as StandardMaterial3D

    _left_arm = Node3D.new()
    _left_arm.position = Vector3(-0.48, 1.42, 0)
    _torso.add_child(_left_arm)
    _part(_left_arm, _box(Vector3(0.34, 0.38, 0.34), gold), Vector3(0, 0, 0), gold)
    _part(_left_arm, _box(Vector3(0.25, 0.3, 0.29), red_light), Vector3(0, -0.4, 0), red_light)
    _part(_left_arm, _box(Vector3(0.13, 0.22, 0.08), reactor_blue), Vector3(0, -0.72, 0.16), reactor_blue, true)
    _part(_left_arm, _box(Vector3(0.22, 0.52, 0.24), red), Vector3(0, -0.39, 0), red)
    _part(_left_arm, _box(Vector3(0.23, 0.18, 0.25), gold), Vector3(0, -0.72, 0), gold)
    _right_arm = Node3D.new()
    _right_arm.position = Vector3(0.48, 1.42, 0)
    _torso.add_child(_right_arm)
    _part(_right_arm, _box(Vector3(0.34, 0.38, 0.34), gold), Vector3(0, 0, 0), gold)
    _part(_right_arm, _box(Vector3(0.25, 0.3, 0.29), red_light), Vector3(0, -0.4, 0), red_light)
    _part(_right_arm, _box(Vector3(0.13, 0.22, 0.08), reactor_blue), Vector3(0, -0.72, 0.16), reactor_blue, true)
    _part(_right_arm, _box(Vector3(0.22, 0.52, 0.24), red), Vector3(0, -0.39, 0), red)
    _part(_right_arm, _box(Vector3(0.23, 0.18, 0.25), gold), Vector3(0, -0.72, 0), gold)

    _left_leg = Node3D.new()
    _left_leg.position = Vector3(-0.19, 0.72, 0)
    visual.add_child(_left_leg)
    _part(_left_leg, _box(Vector3(0.27, 0.62, 0.3), red), Vector3(0, -0.3, 0), red)
    _part(_left_leg, _box(Vector3(0.3, 0.18, 0.42), gold), Vector3(0, -0.63, 0.04), gold)
    _right_leg = Node3D.new()
    _right_leg.position = Vector3(0.19, 0.72, 0)
    visual.add_child(_right_leg)
    _part(_right_leg, _box(Vector3(0.27, 0.62, 0.3), red), Vector3(0, -0.3, 0), red)
    _part(_right_leg, _box(Vector3(0.3, 0.18, 0.42), gold), Vector3(0, -0.63, 0.04), gold)
    _part(_left_leg, _box(Vector3(0.31, 0.22, 0.34), gold), Vector3(0, -0.35, 0.17), gold)
    _part(_right_leg, _box(Vector3(0.31, 0.22, 0.34), gold), Vector3(0, -0.35, 0.17), gold)

    # Twin back thrusters and a luminous spine complete the armored silhouette.
    _part(_torso, _box(Vector3(0.18, 0.62, 0.22), dark), Vector3(-0.24, 1.12, -0.25), dark)
    _part(_torso, _box(Vector3(0.18, 0.62, 0.22), dark), Vector3(0.24, 1.12, -0.25), dark)
    _part(_torso, _box(Vector3(0.12, 0.58, 0.07), reactor_blue), Vector3(0, 1.15, -0.22), reactor_blue, true)

func _input(event: InputEvent) -> void:
    # Reserve the central-right area for camera dragging. Bottom-right buttons
    # and the top-right flight toggle are deliberately excluded.
    var screen_size := get_viewport().get_visible_rect().size
    if event is InputEventScreenTouch:
        if event.pressed:
            var camera_zone := event.position.x > screen_size.x * 0.48 and event.position.y > screen_size.y * 0.18 and event.position.y < screen_size.y * 0.62
            if camera_zone and _active_camera_touch == -1:
                _active_camera_touch = event.index
        elif event.index == _active_camera_touch:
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
    var input_dir := Input.get_vector("move_left", "move_right", "move_forward", "move_back")
    var camera_yaw: float = $CameraPivot.rotation.y
    var direction := Vector3(input_dir.x, 0.0, input_dir.y).rotated(Vector3.UP, camera_yaw).normalized()

    if _flying:
        var vertical := Input.get_action_strength("fly_up") - Input.get_action_strength("fly_down")
        velocity.y = vertical * 7.0
        if absf(vertical) < 0.05:
            velocity.y = sin(_anim_time * 2.0) * 0.35
        var fly_direction := direction
        var speed := flight_speed if Input.is_action_pressed("sprint") else flight_speed * 0.72
        velocity.x = move_toward(velocity.x, fly_direction.x * speed, acceleration * delta)
        velocity.z = move_toward(velocity.z, fly_direction.z * speed, acceleration * delta)
    else:
        if not is_on_floor():
            velocity.y -= gravity * delta
        var speed := run_speed if Input.is_action_pressed("sprint") else walk_speed
        if direction.length() > 0.05:
            velocity.x = move_toward(velocity.x, direction.x * speed, acceleration * delta)
            velocity.z = move_toward(velocity.z, direction.z * speed, acceleration * delta)
        else:
            velocity.x = move_toward(velocity.x, 0.0, acceleration * delta)
            velocity.z = move_toward(velocity.z, 0.0, acceleration * delta)

    if direction.length() > 0.05:
        $Visual.rotation.y = lerp_angle($Visual.rotation.y, atan2(direction.x, direction.z), 9.0 * delta)
    if Input.is_action_just_pressed("punch"):
        _punch_timer = 0.28
        _punch_audio.play()
        var world := get_tree().get_first_node_in_group("city_world")
        if world != null:
            world.attack_nearby_pedestrian(global_position, -global_transform.basis.z)
    move_and_slide()

func _process(delta: float) -> void:
    _anim_time += delta
    var moving := Vector2(velocity.x, velocity.z).length() > 0.7
    if moving and not _flying:
        _footstep_timer -= delta
        if _footstep_timer <= 0.0:
            _footstep_audio.play()
            _footstep_timer = 0.31 if Input.is_action_pressed("sprint") else 0.43
    else:
        _footstep_timer = 0.0
    if _flying:
        _left_arm.rotation.x = lerp(_left_arm.rotation.x, -1.15, 7.0 * delta)
        _right_arm.rotation.x = lerp(_right_arm.rotation.x, -1.15, 7.0 * delta)
        _left_leg.rotation.x = lerp(_left_leg.rotation.x, 0.55, 6.0 * delta)
        _right_leg.rotation.x = lerp(_right_leg.rotation.x, 0.55, 6.0 * delta)
        _torso.position.y = sin(_anim_time * 3.0) * 0.035
        _reactor_material.emission_energy_multiplier = 3.0 + sin(_anim_time * 8.0) * 0.7
    else:
        # GTA III-inspired locomotion: strong alternating poses and a firm, weighty torso.
        var gait_speed := 8.5 if Input.is_action_pressed("sprint") else 7.0
        var raw_pose := sin(_anim_time * gait_speed)
        var swing := snappedf(raw_pose * (0.66 if moving else 0.02), 0.10)
        _left_arm.rotation.x = lerp(_left_arm.rotation.x, swing * 0.78, 13.0 * delta)
        _right_arm.rotation.x = lerp(_right_arm.rotation.x, -swing * 0.78, 13.0 * delta)
        _left_leg.rotation.x = lerp(_left_leg.rotation.x, -swing, 13.0 * delta)
        _right_leg.rotation.x = lerp(_right_leg.rotation.x, swing, 13.0 * delta)
        _torso.position.y = (maxf(0.0, sin(_anim_time * gait_speed * 2.0)) * 0.055 if moving else 0.0)
        _torso.rotation.z = lerp(_torso.rotation.z, -raw_pose * 0.025 if moving else 0.0, 9.0 * delta)
        if _punch_timer > 0.0:
            _punch_timer = maxf(0.0, _punch_timer - delta)
            var punch_weight := _punch_timer / 0.28
            _right_arm.rotation.x = lerp(_right_arm.rotation.x, -1.65, 18.0 * delta)
            _right_arm.rotation.z = lerp(_right_arm.rotation.z, -0.22 * punch_weight, 18.0 * delta)
        else:
            _right_arm.rotation.z = lerp(_right_arm.rotation.z, 0.0, 12.0 * delta)
        _reactor_material.emission_energy_multiplier = 2.2 + sin(_anim_time * 4.0) * 0.35
