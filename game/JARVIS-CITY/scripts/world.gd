extends Node3D

var _window_material: StandardMaterial3D
var _road_material: StandardMaterial3D
var _lamp_material: StandardMaterial3D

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
    env.ambient_light_energy = 0.8
    env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
    env_node.environment = env
    add_child(env_node)

    var sun := DirectionalLight3D.new()
    sun.rotation_degrees = Vector3(-48, -32, 0)
    sun.light_energy = 1.15
    sun.shadow_enabled = false
    add_child(sun)

    _window_material = StandardMaterial3D.new()
    _window_material.albedo_color = Color(0.18, 0.62, 0.82)
    _window_material.emission_enabled = true
    _window_material.emission = Color(0.08, 0.28, 0.42)
    _window_material.emission_energy_multiplier = 0.55
    _window_material.roughness = 0.28

    _road_material = StandardMaterial3D.new()
    _road_material.albedo_color = Color(0.055, 0.065, 0.075)
    _lamp_material = StandardMaterial3D.new()
    _lamp_material.albedo_color = Color(1.0, 0.78, 0.38)
    _lamp_material.emission_enabled = true
    _lamp_material.emission = Color(1.0, 0.55, 0.18)
    _lamp_material.emission_energy_multiplier = 1.4

func _add_box(size: Vector3, pos: Vector3, color: Color, solid: bool = true, parent: Node3D = null) -> Node3D:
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
    var target: Node3D = self if parent == null else parent
    target.add_child(holder)
    return holder

func _add_road_marking(size: Vector3, pos: Vector3) -> void:
    _add_box(size, pos, Color(0.88, 0.82, 0.62), false)

func _build_roads() -> void:
    for lane in [-50.0, -25.0, 0.0, 25.0, 50.0]:
        _add_box(Vector3(150, 0.07, 8), Vector3(0, 0.015, lane), Color(0.055, 0.065, 0.075), false)
        _add_box(Vector3(8, 0.075, 150), Vector3(lane, 0.02, 0), Color(0.055, 0.065, 0.075), false)
        for dash in range(-7, 8):
            var p := float(dash) * 9.0
            _add_road_marking(Vector3(3.2, 0.025, 0.16), Vector3(p, 0.07, lane))
            _add_road_marking(Vector3(0.16, 0.025, 3.2), Vector3(lane, 0.075, p))

    for edge in [-54.5, -29.5, -4.5, 20.5, 45.5, 54.5]:
        _add_box(Vector3(150, 0.12, 1.2), Vector3(0, 0.06, edge), Color(0.38, 0.39, 0.38), false)
        _add_box(Vector3(1.2, 0.12, 150), Vector3(edge, 0.065, 0), Color(0.38, 0.39, 0.38), false)

func _add_building(center: Vector3, height: float, color: Color, floors: int) -> void:
    var width := 12.0
    var body := _add_box(Vector3(width, height, width), center + Vector3(0, height * 0.5, 0), color)
    _add_box(Vector3(width + 0.7, 0.45, width + 0.7), center + Vector3(0, height + 0.2, 0), color.lightened(0.18), false, body)

    var floor_height := height / float(floors + 1)
    for floor in range(floors):
        var y := 2.0 + float(floor) * floor_height
        for col in range(3):
            var x := -4.0 + float(col) * 4.0
            _add_box(Vector3(1.75, 1.25, 0.12), center + Vector3(x, y, -6.08), Color(0.12, 0.19, 0.24), false, body)
            _add_box(Vector3(0.12, 1.3, 0.14), center + Vector3(x - 0.9, y, -6.1), Color(0.72, 0.75, 0.74), false, body)
            _add_box(Vector3(0.12, 1.3, 0.14), center + Vector3(x + 0.9, y, -6.1), Color(0.72, 0.75, 0.74), false, body)
        for col in range(2):
            var side_z := -3.0 + float(col) * 6.0
            _add_box(Vector3(0.12, 1.2, 1.7), center + Vector3(6.08, y, side_z), Color(0.12, 0.2, 0.26), false, body)

func _add_tree(pos: Vector3) -> void:
    var trunk := CylinderMesh.new()
    trunk.top_radius = 0.18
    trunk.bottom_radius = 0.28
    trunk.height = 2.2
    var trunk_node := MeshInstance3D.new()
    trunk_node.mesh = trunk
    trunk_node.position = pos + Vector3(0, 1.1, 0)
    var bark := StandardMaterial3D.new()
    bark.albedo_color = Color(0.28, 0.16, 0.09)
    trunk_node.material_override = bark
    add_child(trunk_node)

    var crown := SphereMesh.new()
    crown.radius = 1.35
    crown.height = 2.5
    var crown_node := MeshInstance3D.new()
    crown_node.mesh = crown
    crown_node.position = pos + Vector3(0, 2.8, 0)
    var leaves := StandardMaterial3D.new()
    leaves.albedo_color = Color(0.12, 0.34, 0.2)
    crown_node.material_override = leaves
    add_child(crown_node)

func _build_park() -> void:
    _add_box(Vector3(18, 0.18, 18), Vector3(37.5, 0.12, 37.5), Color(0.12, 0.3, 0.16), false)
    _add_box(Vector3(2.2, 0.2, 18), Vector3(37.5, 0.22, 37.5), Color(0.58, 0.55, 0.45), false)
    for x in [-5.5, 5.5]:
        for z in [-5.5, 5.5]:
            _add_tree(Vector3(37.5 + x, 0.25, 37.5 + z))
    _add_box(Vector3(3.0, 0.55, 2.2), Vector3(37.5, 0.55, 43.5), Color(0.42, 0.25, 0.12), false)

func _build_street_lamps() -> void:
    for x in [-44.0, -19.0, 6.0, 31.0, 56.0]:
        for z in [-44.0, -19.0, 6.0, 31.0, 56.0]:
            _add_box(Vector3(0.18, 4.0, 0.18), Vector3(x, 2.0, z), Color(0.12, 0.14, 0.16), false)
            var lamp := MeshInstance3D.new()
            var sphere := SphereMesh.new()
            sphere.radius = 0.24
            sphere.height = 0.48
            lamp.mesh = sphere
            lamp.position = Vector3(x, 4.15, z)
            lamp.material_override = _lamp_material
            add_child(lamp)

func _build_district() -> void:
    _add_box(Vector3(150, 0.4, 150), Vector3(0, -0.25, 0), Color(0.19, 0.22, 0.22))
    _build_roads()

    var colors: Array[Color] = [
        Color(0.25, 0.31, 0.36),
        Color(0.39, 0.34, 0.29),
        Color(0.22, 0.29, 0.34),
        Color(0.43, 0.45, 0.44),
        Color(0.3, 0.25, 0.24)
    ]
    var index := 0
    for x in [-37.5, -12.5, 12.5, 37.5]:
        for z in [-37.5, -12.5, 12.5, 37.5]:
            if x == 37.5 and z == 37.5:
                continue
            var height := 13.0 + float(posmod(index * 7, 5)) * 4.0
            var floors := int(height / 3.5)
            _add_building(Vector3(x, 0, z), height, colors[index % colors.size()], floors)
            index += 1

    _build_park()
    _build_street_lamps()
