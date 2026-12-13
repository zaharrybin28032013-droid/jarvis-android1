extends Node3D

func _ready() -> void:
    _setup_lighting()
    _build_district()

func _setup_lighting() -> void:
    var env_node := WorldEnvironment.new()
    var env := Environment.new()
    env.background_mode = Environment.BG_SKY
    env.sky = Sky.new()
    env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
    env.ambient_light_color = Color(0.48, 0.58, 0.7)
    env.ambient_light_energy = 0.7
    env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
    env_node.environment = env
    add_child(env_node)
    var sun := DirectionalLight3D.new()
    sun.rotation_degrees = Vector3(-48, -32, 0)
    sun.light_energy = 1.1
    sun.shadow_enabled = false
    add_child(sun)

func _add_box(size: Vector3, pos: Vector3, color: Color, solid: bool = true) -> void:
    var holder: Node3D
    if solid:
        holder = StaticBody3D.new()
        var collision := CollisionShape3D.new()
        var shape := BoxShape3D.new()
        shape.size = size
        collision.shape = shape
        holder.add_child(collision)
    else:
        holder = Node3D.new()
    holder.position = pos
    var mesh_instance := MeshInstance3D.new()
    var mesh := BoxMesh.new()
    mesh.size = size
    mesh_instance.mesh = mesh
    var material := StandardMaterial3D.new()
    material.albedo_color = color
    material.roughness = 0.82
    mesh_instance.material_override = material
    holder.add_child(mesh_instance)
    add_child(holder)

func _build_district() -> void:
    _add_box(Vector3(150, 0.4, 150), Vector3(0, -0.25, 0), Color(0.19, 0.22, 0.22))
    _add_box(Vector3(150, 0.08, 12), Vector3(0, 0.01, 0), Color(0.055, 0.06, 0.07), false)
    _add_box(Vector3(12, 0.08, 150), Vector3(0, 0.02, 0), Color(0.055, 0.06, 0.07), false)
    var colors: Array[Color] = [Color(0.36, 0.42, 0.47), Color(0.48, 0.43, 0.36), Color(0.28, 0.35, 0.39), Color(0.53, 0.55, 0.54)]
    for x in range(-3, 4):
        for z in range(-3, 4):
            if abs(x) <= 1 or abs(z) <= 1:
                continue
            var height := 8.0 + float(posmod(x * 13 + z * 7, 5)) * 2.0
            var color: Color = colors[posmod(x * 3 + z * 5, colors.size())]
            _add_box(Vector3(9.0, height, 9.0), Vector3(x * 18.0, height * 0.5, z * 18.0), color)
