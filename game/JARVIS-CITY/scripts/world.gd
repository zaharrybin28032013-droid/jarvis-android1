extends Node3D

var _window_material: StandardMaterial3D
var _lamp_material: StandardMaterial3D

const CITY_LIMIT := 140.0
const ROAD_STEP := 32.0
const BUILDING_WIDTH := 12.5

func _ready() -> void:
    _setup_lighting()
    _build_district()

func _setup_lighting() -> void:
    var env_node := WorldEnvironment.new()
    var env := Environment.new()
    env.background_mode = Environment.BG_SKY
    var sky := Sky.new()
    var sky_material := ProceduralSkyMaterial.new()
    sky_material.sky_top_color = Color(0.055, 0.19, 0.42)
    sky_material.sky_horizon_color = Color(0.48, 0.72, 0.91)
    sky_material.ground_bottom_color = Color(0.12, 0.16, 0.2)
    sky_material.ground_horizon_color = Color(0.58, 0.68, 0.72)
    sky_material.sun_angle_max = 18.0
    sky_material.sun_curve = 0.12
    sky.sky_material = sky_material
    env.sky = sky
    env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
    env.ambient_light_color = Color(0.48, 0.62, 0.78)
    env.ambient_light_energy = 0.85
    env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
    env.fog_enabled = true
    env.fog_light_color = Color(0.48, 0.67, 0.82)
    env.fog_density = 0.0018
    env.fog_sky_affect = 0.65
    env_node.environment = env
    add_child(env_node)

    var sun := DirectionalLight3D.new()
    sun.rotation_degrees = Vector3(-42, -28, 0)
    sun.light_color = Color(1.0, 0.91, 0.78)
    sun.light_energy = 1.25
    sun.shadow_enabled = false
    add_child(sun)

    _window_material = StandardMaterial3D.new()
    _window_material.albedo_color = Color(0.16, 0.38, 0.52)
    _window_material.emission_enabled = true
    _window_material.emission = Color(0.045, 0.16, 0.25)
    _window_material.emission_energy_multiplier = 0.35
    _window_material.roughness = 0.24

    _lamp_material = StandardMaterial3D.new()
    _lamp_material.albedo_color = Color(1.0, 0.78, 0.42)
    _lamp_material.emission_enabled = true
    _lamp_material.emission = Color(1.0, 0.52, 0.16)
    _lamp_material.emission_energy_multiplier = 1.2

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
    material.roughness = 0.78
    mesh_instance.material_override = material
    holder.add_child(mesh_instance)
    var target: Node3D = self if parent == null else parent
    target.add_child(holder)
    return holder

func _add_road_marking(size: Vector3, pos: Vector3) -> void:
    _add_box(size, pos, Color(0.88, 0.83, 0.68), false)

func _build_roads() -> void:
    var road_color := Color(0.045, 0.055, 0.068)
    var asphalt_edge := Color(0.24, 0.27, 0.29)
    for lane in range(-4, 5):
        var p := float(lane) * ROAD_STEP
        _add_box(Vector3(CITY_LIMIT * 2.0, 0.08, 9.0), Vector3(0, 0.015, p), road_color, false)
        _add_box(Vector3(9.0, 0.08, CITY_LIMIT * 2.0), Vector3(p, 0.02, 0), road_color, false)
        _add_box(Vector3(CITY_LIMIT * 2.0, 0.1, 0.35), Vector3(0, 0.08, p - 4.7), asphalt_edge, false)
        _add_box(Vector3(CITY_LIMIT * 2.0, 0.1, 0.35), Vector3(0, 0.08, p + 4.7), asphalt_edge, false)
        _add_box(Vector3(0.35, 0.1, CITY_LIMIT * 2.0), Vector3(p - 4.7, 0.085, 0), asphalt_edge, false)
        _add_box(Vector3(0.35, 0.1, CITY_LIMIT * 2.0), Vector3(p + 4.7, 0.085, 0), asphalt_edge, false)
        for dash in range(-15, 16):
            var d := float(dash) * 9.0
            _add_road_marking(Vector3(3.2, 0.025, 0.15), Vector3(d, 0.075, p))
            _add_road_marking(Vector3(0.15, 0.025, 3.2), Vector3(p, 0.08, d))

func _add_window(parent: Node3D, size: Vector3, pos: Vector3) -> void:
    var pane := MeshInstance3D.new()
    var mesh := BoxMesh.new()
    mesh.size = size
    pane.mesh = mesh
    pane.position = pos
    pane.material_override = _window_material
    parent.add_child(pane)

func _add_building(center: Vector3, height: float, color: Color, floors: int) -> void:
    var body := _add_box(
        Vector3(BUILDING_WIDTH, height, BUILDING_WIDTH),
        center + Vector3(0, height * 0.5, 0),
        color
    )
    var half := BUILDING_WIDTH * 0.5
    _add_box(
        Vector3(BUILDING_WIDTH + 0.9, 0.5, BUILDING_WIDTH + 0.9),
        Vector3(0, height * 0.5 + 0.22, 0),
        color.lightened(0.2),
        false,
        body
    )
    _add_box(
        Vector3(BUILDING_WIDTH + 0.25, 0.32, BUILDING_WIDTH + 0.25),
        Vector3(0, -height * 0.5 + 0.16, 0),
        color.darkened(0.18),
        false,
        body
    )

    var floor_step := maxf(2.8, (height - 3.0) / float(maxi(floors, 1)))
    for floor in range(floors):
        var y := -height * 0.5 + 2.0 + float(floor) * floor_step
        if y > height * 0.5 - 1.0:
            continue
        for col in range(3):
            var x := -3.8 + float(col) * 3.8
            _add_window(body, Vector3(1.65, 1.2, 0.12), Vector3(x, y, -half - 0.065))
            _add_window(body, Vector3(1.65, 1.2, 0.12), Vector3(x, y, half + 0.065))
            _add_window(body, Vector3(0.12, 1.2, 1.65), Vector3(-half - 0.065, y, x))
            _add_window(body, Vector3(0.12, 1.2, 1.65), Vector3(half + 0.065, y, x))

func _add_tree(pos: Vector3) -> void:
    var trunk := MeshInstance3D.new()
    var trunk_mesh := CylinderMesh.new()
    trunk_mesh.top_radius = 0.16
    trunk_mesh.bottom_radius = 0.24
    trunk_mesh.height = 2.1
    trunk.mesh = trunk_mesh
    trunk.position = pos + Vector3(0, 1.05, 0)
    var bark := StandardMaterial3D.new()
    bark.albedo_color = Color(0.28, 0.16, 0.09)
    trunk.material_override = bark
    add_child(trunk)

    var crown := MeshInstance3D.new()
    var crown_mesh := SphereMesh.new()
    crown_mesh.radius = 1.25
    crown_mesh.height = 2.35
    crown.mesh = crown_mesh
    crown.position = pos + Vector3(0, 2.55, 0)
    var leaves := StandardMaterial3D.new()
    leaves.albedo_color = Color(0.1, 0.32, 0.18)
    crown.material_override = leaves
    add_child(crown)

func _build_park(center: Vector3) -> void:
    _add_box(Vector3(25, 0.18, 25), center + Vector3(0, 0.12, 0), Color(0.12, 0.29, 0.16), false)
    _add_box(Vector3(3.0, 0.2, 25), center + Vector3(0, 0.23, 0), Color(0.58, 0.55, 0.45), false)
    _add_box(Vector3(25, 0.2, 3.0), center + Vector3(0, 0.24, 0), Color(0.58, 0.55, 0.45), false)
    for x in [-8.0, 8.0]:
        for z in [-8.0, 8.0]:
            _add_tree(center + Vector3(x, 0.25, z))
    _add_box(Vector3(3.2, 0.55, 2.0), center + Vector3(0, 0.55, 9.0), Color(0.42, 0.25, 0.12), false)

func _build_street_lamps() -> void:
    for x in range(-120, 121, 32):
        for z in range(-120, 121, 32):
            _add_box(Vector3(0.16, 4.0, 0.16), Vector3(float(x) + 6.0, 2.0, float(z) + 6.0), Color(0.12, 0.14, 0.16), false)
            var lamp := MeshInstance3D.new()
            var sphere := SphereMesh.new()
            sphere.radius = 0.2
            sphere.height = 0.4
            lamp.mesh = sphere
            lamp.position = Vector3(float(x) + 6.0, 4.1, float(z) + 6.0)
            lamp.material_override = _lamp_material
            add_child(lamp)

func _build_district() -> void:
    _add_box(Vector3(CITY_LIMIT * 2.0, 0.5, CITY_LIMIT * 2.0), Vector3(0, -0.3, 0), Color(0.2, 0.23, 0.23))
    _build_roads()

    var colors: Array[Color] = [
        Color(0.25, 0.32, 0.38),
        Color(0.39, 0.34, 0.29),
        Color(0.22, 0.3, 0.36),
        Color(0.43, 0.45, 0.45),
        Color(0.31, 0.26, 0.25),
        Color(0.22, 0.27, 0.31)
    ]
    var index := 0
    for x in range(-96, 97, 32):
        for z in range(-96, 97, 32):
            if x == 64 and z == 64:
                continue
            var height := 14.0 + float(posmod(index * 7, 7)) * 4.0
            var floors := int(height / 3.2)
            _add_building(Vector3(float(x), 0, float(z)), height, colors[index % colors.size()], floors)
            index += 1

    _build_park(Vector3(64, 0, 64))
    _build_street_lamps()
