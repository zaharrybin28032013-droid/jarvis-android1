extends Node3D

var _window_material: StandardMaterial3D
var _lamp_material: StandardMaterial3D
var _glass_material: StandardMaterial3D
var _surface_texture: NoiseTexture2D
var _traffic: Array[Dictionary] = []
var _pedestrians: Array[Dictionary] = []
var _simulation_time := 0.0
var _npc_tick := 0.0
var money := 0
var wanted_level := 0
var _wanted_decay := 0.0
const NPC_UPDATE_STEP := 0.033
const WORLD_DRAW_DISTANCE := 255.0

const CITY_LIMIT := 620.0
const ROAD_STEP := 48.0
const BUILDING_WIDTH := 18.0

func _ready() -> void:
    add_to_group("city_world")
    randomize()
    _setup_lighting()
    _build_city()
    _build_starting_view()
    _build_san_andreas_regions()
    _spawn_traffic()
    _spawn_pedestrians()
    _spawn_police()

func _process(delta: float) -> void:
    _simulation_time += delta
    _wanted_decay += delta
    if wanted_level > 0 and _wanted_decay >= 35.0:
        wanted_level -= 1
        _wanted_decay = 0.0
    for car in _traffic:
        var node: Node3D = car["node"]
        var axis: int = car["axis"]
        var speed: float = car["speed"]
        if car.has("wheels"):
            for wheel in car["wheels"]:
                (wheel as Node3D).rotation.x += speed * delta * 2.2
        if car.has("siren"):
            var siren: MeshInstance3D = car["siren"]
            siren.visible = int(_simulation_time * 5.0) % 2 == 0
        node.position.y = sin(_simulation_time * 3.0 + float(car["phase"])) * 0.025
        if axis == 0:
            node.position.x += speed * delta
            if node.position.x > CITY_LIMIT:
                node.position.x = -CITY_LIMIT
        else:
            node.position.z += speed * delta
            if node.position.z > CITY_LIMIT:
                node.position.z = -CITY_LIMIT
    _npc_tick += delta
    if _npc_tick < NPC_UPDATE_STEP:
        return
    var npc_delta := _npc_tick
    _npc_tick = 0.0
    for person in _pedestrians:
        var node: Node3D = person["node"]
        var direction: Vector3 = person["direction"]
        node.position += direction * float(person["speed"]) * npc_delta
        var phase: float = float(person["phase"]) + npc_delta * 8.2
        person["phase"] = phase
        # Chunky, readable early-2000s walk cycle: held poses with a strong opposite arm/leg swing.
        var raw_pose := sin(phase)
        var swing := snappedf(raw_pose * 0.58, 0.12)
        (person["left_leg"] as Node3D).rotation.x = swing
        (person["right_leg"] as Node3D).rotation.x = -swing
        (person["left_arm"] as Node3D).rotation.x = -swing * 0.72 - 0.08
        (person["right_arm"] as Node3D).rotation.x = swing * 0.72 - 0.08
        node.position.y = maxf(0.0, sin(phase * 2.0)) * 0.055
        node.rotation.z = raw_pose * 0.025
        if node.position.x > CITY_LIMIT or node.position.x < -CITY_LIMIT or node.position.z > CITY_LIMIT or node.position.z < -CITY_LIMIT:
            node.position = person["start"]

func _setup_lighting() -> void:
    var env_node := WorldEnvironment.new()
    var env := Environment.new()
    env.background_mode = Environment.BG_SKY
    var sky := Sky.new()
    var sky_material := ProceduralSkyMaterial.new()
    sky_material.sky_top_color = Color(0.025, 0.075, 0.19)
    sky_material.sky_horizon_color = Color(0.42, 0.62, 0.78)
    sky_material.ground_bottom_color = Color(0.055, 0.075, 0.09)
    sky_material.ground_horizon_color = Color(0.35, 0.43, 0.48)
    sky_material.sun_angle_max = 12.0
    sky_material.sun_curve = 0.08
    sky.sky_material = sky_material
    env.sky = sky
    env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
    env.ambient_light_color = Color(0.48, 0.59, 0.72)
    env.ambient_light_energy = 0.72
    env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
    env.tonemap_exposure = 1.08
    env.fog_enabled = true
    env.fog_light_color = Color(0.42, 0.58, 0.72)
    env.fog_density = 0.00115
    env.fog_sky_affect = 0.7
    env_node.environment = env
    add_child(env_node)

    var sun := DirectionalLight3D.new()
    sun.rotation_degrees = Vector3(-48, -32, 0)
    sun.light_color = Color(1.0, 0.88, 0.72)
    sun.light_energy = 1.35
    sun.shadow_enabled = true
    sun.directional_shadow_max_distance = 48.0
    add_child(sun)

    # Small seamless noise map gives the world the grainy, low-resolution texture feel of early 3D games.
    var surface_noise := FastNoiseLite.new()
    surface_noise.noise_type = FastNoiseLite.TYPE_SIMPLEX
    surface_noise.frequency = 0.075
    surface_noise.fractal_octaves = 2
    _surface_texture = NoiseTexture2D.new()
    _surface_texture.width = 64
    _surface_texture.height = 64
    _surface_texture.seamless = true
    _surface_texture.generate_mipmaps = true
    _surface_texture.noise = surface_noise
    var surface_ramp := Gradient.new()
    surface_ramp.colors = PackedColorArray([Color(0.72, 0.72, 0.72), Color(1.0, 1.0, 1.0)])
    var surface_ramp_texture := GradientTexture1D.new()
    surface_ramp_texture.gradient = surface_ramp
    _surface_texture.color_ramp = surface_ramp_texture

    _window_material = StandardMaterial3D.new()
    _window_material.albedo_color = Color(0.035, 0.13, 0.2)
    _window_material.metallic = 0.58
    _window_material.roughness = 0.16
    _window_material.emission_enabled = true
    _window_material.emission = Color(0.015, 0.08, 0.15)
    _window_material.emission_energy_multiplier = 0.28

    _glass_material = StandardMaterial3D.new()
    _glass_material.albedo_color = Color(0.12, 0.24, 0.32)
    _glass_material.metallic = 0.72
    _glass_material.roughness = 0.12

    _lamp_material = StandardMaterial3D.new()
    _lamp_material.albedo_color = Color(1.0, 0.78, 0.42)
    _lamp_material.emission_enabled = true
    _lamp_material.emission = Color(1.0, 0.48, 0.12)
    _lamp_material.emission_energy_multiplier = 1.5

func _material(color: Color, metallic: float = 0.0, roughness: float = 0.78) -> StandardMaterial3D:
    var m := StandardMaterial3D.new()
    m.albedo_color = color
    m.albedo_texture = _surface_texture
    m.metallic = metallic
    m.roughness = roughness
    return m

func _add_box(size: Vector3, pos: Vector3, color: Color, solid: bool = true, parent: Node3D = null, metallic: float = 0.0, roughness: float = 0.78) -> Node3D:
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
    mesh_instance.material_override = _material(color, metallic, roughness)
    mesh_instance.visibility_range_end = WORLD_DRAW_DISTANCE
    if not solid:
        mesh_instance.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
    holder.add_child(mesh_instance)
    (self if parent == null else parent).add_child(holder)
    return holder

func _build_roads() -> void:
    var asphalt := Color(0.035, 0.045, 0.058)
    var curb := Color(0.28, 0.31, 0.33)
    for lane in range(-4, 5):
        var p := float(lane) * ROAD_STEP
        _add_box(Vector3(CITY_LIMIT * 2.0, 0.1, 12.0), Vector3(0, 0.0, p), asphalt, false)
        _add_box(Vector3(12.0, 0.1, CITY_LIMIT * 2.0), Vector3(p, 0.005, 0), asphalt, false)
        for side in [-1.0, 1.0]:
            _add_box(Vector3(CITY_LIMIT * 2.0, 0.16, 0.42), Vector3(0, 0.08, p + side * 6.25), curb, false)
            _add_box(Vector3(0.42, 0.16, CITY_LIMIT * 2.0), Vector3(p + side * 6.25, 0.08, 0), curb, false)
        for dash in range(-9, 10):
            var d := float(dash) * 24.0
            _add_box(Vector3(5.0, 0.025, 0.18), Vector3(d, 0.065, p), Color(0.88, 0.82, 0.63), false)
            _add_box(Vector3(0.18, 0.025, 5.0), Vector3(p, 0.07, d), Color(0.88, 0.82, 0.63), false)

func _add_window(parent: Node3D, size: Vector3, pos: Vector3) -> void:
    var pane := MeshInstance3D.new()
    var mesh := BoxMesh.new()
    mesh.size = size
    pane.mesh = mesh
    pane.position = pos
    pane.material_override = _window_material
    pane.visibility_range_end = WORLD_DRAW_DISTANCE
    pane.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
    parent.add_child(pane)

func _add_building(center: Vector3, height: float, color: Color, style: int) -> void:
    var body := _add_box(Vector3(BUILDING_WIDTH, height, BUILDING_WIDTH), center + Vector3(0, height * 0.5, 0), color, true, null, 0.18, 0.68)
    var half := BUILDING_WIDTH * 0.5
    var trim := color.lightened(0.22)
    _add_box(Vector3(BUILDING_WIDTH + 1.1, 0.65, BUILDING_WIDTH + 1.1), Vector3(0, height * 0.5 + 0.25, 0), trim, false, body, 0.35, 0.42)
    _add_box(Vector3(BUILDING_WIDTH + 0.35, 0.35, BUILDING_WIDTH + 0.35), Vector3(0, -height * 0.5 + 0.18, 0), color.darkened(0.22), false, body, 0.25, 0.58)
    # Continuous facade bands and window frames make the walls read as solid buildings.
    var levels := 3
    for floor in range(levels):
        var y := -height * 0.5 + 3.0 + float(floor) * ((height - 5.0) / float(levels))
        for col in range(2):
            var x := -4.1 + float(col) * 8.2
            _add_box(Vector3(2.75, 1.75, 0.18), Vector3(x, y, -half - 0.105), Color(0.12, 0.16, 0.2), false, body, 0.42, 0.3)
            _add_window(body, Vector3(2.35, 1.35, 0.1), Vector3(x, y, -half - 0.21))
            _add_box(Vector3(2.75, 1.75, 0.18), Vector3(x, y, half + 0.105), Color(0.12, 0.16, 0.2), false, body, 0.42, 0.3)
            _add_window(body, Vector3(2.35, 1.35, 0.1), Vector3(x, y, half + 0.21))
            _add_box(Vector3(0.18, 1.75, 2.75), Vector3(-half - 0.105, y, x), Color(0.12, 0.16, 0.2), false, body, 0.42, 0.3)
            _add_window(body, Vector3(0.1, 1.35, 2.35), Vector3(-half - 0.21, y, x))
            _add_box(Vector3(0.18, 1.75, 2.75), Vector3(half + 0.105, y, x), Color(0.12, 0.16, 0.2), false, body, 0.42, 0.3)
            _add_window(body, Vector3(0.1, 1.35, 2.35), Vector3(half + 0.21, y, x))
    # Roof machinery and vertical corner strips add a more believable skyline.
    for corner_x in [-7.8, 7.8]:
        for corner_z in [-7.8, 7.8]:
            _add_box(Vector3(0.32, height, 0.32), Vector3(corner_x, 0, corner_z), trim, false, body, 0.55, 0.36)
    _add_box(Vector3(5.0, 1.1, 4.0), Vector3(0, height * 0.5 + 1.0, 0), color.darkened(0.3), false, body, 0.48, 0.5)
    if style % 2 == 0:
        _add_box(Vector3(0.5, height * 0.7, 0.5), Vector3(0, 0, 0), trim, false, body, 0.5, 0.4)

func _add_tree(pos: Vector3) -> void:
    var trunk := MeshInstance3D.new()
    var trunk_mesh := CylinderMesh.new()
    trunk_mesh.top_radius = 0.16
    trunk_mesh.bottom_radius = 0.24
    trunk_mesh.height = 2.1
    trunk.mesh = trunk_mesh
    trunk.position = pos + Vector3(0, 1.05, 0)
    trunk.material_override = _material(Color(0.25, 0.13, 0.07))
    add_child(trunk)
    var crown := MeshInstance3D.new()
    var crown_mesh := SphereMesh.new()
    crown_mesh.radius = 1.35
    crown_mesh.height = 2.5
    crown.mesh = crown_mesh
    crown.position = pos + Vector3(0, 2.55, 0)
    crown.material_override = _material(Color(0.075, 0.28, 0.13), 0.0, 0.9)
    add_child(crown)

func _build_park(center: Vector3) -> void:
    _add_box(Vector3(31, 0.18, 31), center + Vector3(0, 0.12, 0), Color(0.09, 0.26, 0.13), false)
    _add_box(Vector3(3.2, 0.2, 31), center + Vector3(0, 0.23, 0), Color(0.58, 0.55, 0.45), false)
    _add_box(Vector3(31, 0.2, 3.2), center + Vector3(0, 0.24, 0), Color(0.58, 0.55, 0.45), false)
    for x in [-11.0, 11.0]:
        for z in [-11.0, 11.0]:
            _add_tree(center + Vector3(x, 0.25, z))
    _add_box(Vector3(3.4, 0.55, 2.0), center + Vector3(0, 0.55, 10.0), Color(0.4, 0.23, 0.11), false)

func _build_street_lamps() -> void:
    for x in range(-216, 217, 48):
        for z in range(-216, 217, 48):
            _add_box(Vector3(0.16, 4.2, 0.16), Vector3(float(x) + 8.0, 2.1, float(z) + 8.0), Color(0.1, 0.12, 0.15), false, null, 0.7, 0.35)
            var lamp := MeshInstance3D.new()
            var sphere := SphereMesh.new()
            sphere.radius = 0.2
            sphere.height = 0.4
            lamp.mesh = sphere
            lamp.position = Vector3(float(x) + 8.0, 4.25, float(z) + 8.0)
            lamp.material_override = _lamp_material
            add_child(lamp)

func _car_box(parent: Node3D, size: Vector3, pos: Vector3, color: Color, metallic: float = 0.25) -> void:
    var mesh_instance := MeshInstance3D.new()
    var mesh := BoxMesh.new()
    mesh.size = size
    mesh_instance.mesh = mesh
    mesh_instance.position = pos
    mesh_instance.material_override = _material(color, metallic, 0.3)
    mesh_instance.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
    mesh_instance.visibility_range_end = WORLD_DRAW_DISTANCE
    parent.add_child(mesh_instance)

func _spawn_car(pos: Vector3, axis: int, speed: float, color: Color) -> void:
    var car := Node3D.new()
    car.position = pos
    if axis == 1:
        car.rotation.y = PI * 0.5
    add_child(car)
    _car_box(car, Vector3(4.4, 0.72, 2.0), Vector3(0, 0.72, 0), color, 0.65)
    _car_box(car, Vector3(2.35, 0.72, 1.72), Vector3(-0.15, 1.35, 0), color.lightened(0.12), 0.55)
    _car_box(car, Vector3(1.95, 0.43, 1.78), Vector3(-0.15, 1.39, 0), Color(0.035, 0.11, 0.16), 0.7)
    for wx in [-1.35, 1.35]:
        for wz in [-1.02, 1.02]:
            var wheel := MeshInstance3D.new()
            var cylinder := CylinderMesh.new()
            cylinder.top_radius = 0.38
            cylinder.bottom_radius = 0.38
            cylinder.height = 0.22
            wheel.mesh = cylinder
            wheel.rotation.z = PI * 0.5
            wheel.position = Vector3(wx, 0.38, wz)
            wheel.material_override = _material(Color(0.025, 0.028, 0.032), 0.05, 0.9)
            wheel.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
            wheel.visibility_range_end = WORLD_DRAW_DISTANCE
            car.add_child(wheel)
    for side in [-1.0, 1.0]:
        _car_box(car, Vector3(0.16, 0.2, 0.12), Vector3(2.22, 0.82, side * 0.62), Color(1.0, 0.82, 0.48))
        _car_box(car, Vector3(0.12, 0.18, 0.12), Vector3(-2.22, 0.82, side * 0.62), Color(0.9, 0.045, 0.025))
    var car_collider := StaticBody3D.new()
    var car_shape := CollisionShape3D.new()
    var car_box_shape := BoxShape3D.new()
    car_box_shape.size = Vector3(4.5, 1.65, 2.05)
    car_shape.shape = car_box_shape
    car_shape.position.y = 0.9
    car_collider.add_child(car_shape)
    car.add_child(car_collider)
    var wheel_nodes: Array[Node3D] = []
    for child in car.get_children():
        if child is MeshInstance3D and child.mesh is CylinderMesh:
            wheel_nodes.append(child)
    _traffic.append({"node": car, "axis": axis, "speed": speed, "wheels": wheel_nodes, "phase": randf_range(0.0, 6.0)})

func _spawn_traffic() -> void:
    var paints: Array[Color] = [Color(0.72, 0.08, 0.055), Color(0.08, 0.2, 0.72), Color(0.78, 0.79, 0.8), Color(0.08, 0.09, 0.11), Color(0.72, 0.55, 0.12), Color(0.12, 0.42, 0.28)]
    for i in range(6):
        var lane := -3.0 if i % 2 == 0 else 3.0
        var z := float((i % 4) - 2) * ROAD_STEP + lane
        var x := -CITY_LIMIT + float(i) * 38.0
        _spawn_car(Vector3(x, 0.0, z), 0, 7.0 + float(i % 3), paints[i % paints.size()])
    for i in range(4):
        var lane := -3.0 if i % 2 == 0 else 3.0
        var x := float((i % 4) - 2) * ROAD_STEP + lane
        var z := -CITY_LIMIT + float(i) * 48.0
        _spawn_car(Vector3(x, 0.0, z), 1, 6.0 + float(i % 3), paints[(i + 2) % paints.size()])

func _person_part(parent: Node3D, mesh: Mesh, pos: Vector3, color: Color) -> MeshInstance3D:
    var part := MeshInstance3D.new()
    part.mesh = mesh
    part.position = pos
    part.material_override = _material(color, 0.05, 0.78)
    part.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
    part.visibility_range_end = WORLD_DRAW_DISTANCE
    parent.add_child(part)
    return part

func _spawn_pedestrian(pos: Vector3, color: Color) -> void:
    # GTA III-inspired low-poly pedestrian: chunky silhouette, angular clothes and simple face.
    var person := Node3D.new()
    person.position = pos
    add_child(person)
    var skin := Color(0.68, 0.48, 0.34)
    var dark_clothes := color.darkened(0.28)
    var torso_mesh := BoxMesh.new()
    torso_mesh.size = Vector3(0.58, 0.76, 0.34)
    _person_part(person, torso_mesh, Vector3(0, 1.12, 0), color)
    var collar := BoxMesh.new()
    collar.size = Vector3(0.25, 0.12, 0.36)
    _person_part(person, collar, Vector3(0, 1.51, 0), dark_clothes)
    var head_mesh := BoxMesh.new()
    head_mesh.size = Vector3(0.34, 0.39, 0.32)
    _person_part(person, head_mesh, Vector3(0, 1.72, 0), skin)
    # Hair cap and ears create a readable, deliberately simple early-2000s game face.
    var hair := BoxMesh.new()
    hair.size = Vector3(0.36, 0.12, 0.34)
    _person_part(person, hair, Vector3(0, 1.94, -0.005), Color(0.12, 0.085, 0.055))
    for ear_x in [-0.19, 0.19]:
        var ear := BoxMesh.new()
        ear.size = Vector3(0.07, 0.12, 0.10)
        _person_part(person, ear, Vector3(ear_x, 1.72, 0), skin)
    var eye_mesh := BoxMesh.new()
    eye_mesh.size = Vector3(0.045, 0.045, 0.025)
    for eye_x in [-0.075, 0.075]:
        _person_part(person, eye_mesh, Vector3(eye_x, 1.76, 0.17), Color(0.025, 0.025, 0.025))
    var nose := BoxMesh.new()
    nose.size = Vector3(0.055, 0.075, 0.07)
    _person_part(person, nose, Vector3(0, 1.70, 0.19), skin.darkened(0.12))
    var mouth := BoxMesh.new()
    mouth.size = Vector3(0.10, 0.025, 0.025)
    _person_part(person, mouth, Vector3(0, 1.62, 0.17), Color(0.22, 0.055, 0.045))
    var left_leg := Node3D.new()
    left_leg.position = Vector3(-0.16, 0.76, 0)
    person.add_child(left_leg)
    var leg_mesh := BoxMesh.new()
    leg_mesh.size = Vector3(0.22, 0.62, 0.25)
    _person_part(left_leg, leg_mesh, Vector3(0, -0.30, 0), dark_clothes)
    var shoe_mesh := BoxMesh.new()
    shoe_mesh.size = Vector3(0.24, 0.14, 0.34)
    _person_part(left_leg, shoe_mesh, Vector3(0, -0.62, 0.045), Color(0.055, 0.05, 0.045))
    var right_leg := Node3D.new()
    right_leg.position = Vector3(0.16, 0.76, 0)
    person.add_child(right_leg)
    _person_part(right_leg, leg_mesh, Vector3(0, -0.30, 0), dark_clothes)
    _person_part(right_leg, shoe_mesh, Vector3(0, -0.62, 0.045), Color(0.055, 0.05, 0.045))
    var arm_mesh := BoxMesh.new()
    arm_mesh.size = Vector3(0.20, 0.58, 0.23)
    var left_arm := Node3D.new()
    left_arm.position = Vector3(-0.40, 1.36, 0)
    person.add_child(left_arm)
    _person_part(left_arm, arm_mesh, Vector3(0, -0.28, 0), color)
    var hand_mesh := BoxMesh.new()
    hand_mesh.size = Vector3(0.16, 0.18, 0.17)
    _person_part(left_arm, hand_mesh, Vector3(0, -0.62, 0), skin)
    var right_arm := Node3D.new()
    right_arm.position = Vector3(0.40, 1.36, 0)
    person.add_child(right_arm)
    _person_part(right_arm, arm_mesh, Vector3(0, -0.28, 0), color)
    _person_part(right_arm, hand_mesh, Vector3(0, -0.62, 0), skin)
    var direction := Vector3(1, 0, 0) if randi() % 2 == 0 else Vector3(-1, 0, 0)
    person.rotation.y = 0.0 if direction.x > 0 else PI
    person.add_to_group("pedestrians")
    var person_collider := StaticBody3D.new()
    var person_shape_node := CollisionShape3D.new()
    var person_shape := CapsuleShape3D.new()
    person_shape.radius = 0.34
    person_shape.height = 1.85
    person_shape_node.shape = person_shape
    person_shape_node.position.y = 0.92
    person_collider.add_child(person_shape_node)
    person.add_child(person_collider)
    _pedestrians.append({"node": person, "start": pos, "direction": direction, "speed": randf_range(0.65, 1.25), "phase": randf_range(0.0, 6.0), "left_leg": left_leg, "right_leg": right_leg, "left_arm": left_arm, "right_arm": right_arm})

func attack_nearby_pedestrian(origin: Vector3, forward: Vector3) -> bool:
    var best: Dictionary = {}
    var best_distance := 2.25
    for person_data in _pedestrians:
        var person_node: Node3D = person_data["node"]
        if not is_instance_valid(person_node):
            continue
        var offset := person_node.global_position - origin
        var distance := offset.length()
        if distance < best_distance and offset.normalized().dot(forward.normalized()) > 0.05:
            best_distance = distance
            best = person_data
    if best.is_empty():
        return false
    var victim: Node3D = best["node"]
    _pedestrians.erase(best)
    money += randi_range(1, 10)
    wanted_level = mini(5, wanted_level + 1)
    _wanted_decay = 0.0
    victim.queue_free()
    return true

func _spawn_police() -> void:
    var police_paint := Color(0.035, 0.055, 0.09)
    _spawn_car(Vector3(-CITY_LIMIT + 25.0, 0.0, 3.0), 0, 8.5, police_paint)
    var police: Node3D = _traffic[_traffic.size() - 1]["node"]
    var lightbar := MeshInstance3D.new()
    var bar_mesh := BoxMesh.new()
    bar_mesh.size = Vector3(0.75, 0.16, 0.34)
    lightbar.mesh = bar_mesh
    lightbar.position = Vector3(-0.15, 1.83, 0)
    lightbar.material_override = _material(Color(0.1, 0.25, 1.0), 0.2, 0.2)
    police.add_child(lightbar)
    _traffic[_traffic.size() - 1]["siren"] = lightbar

func _spawn_pedestrians() -> void:
    var clothes: Array[Color] = [Color(0.12, 0.28, 0.68), Color(0.55, 0.12, 0.1), Color(0.12, 0.42, 0.28), Color(0.3, 0.3, 0.34), Color(0.68, 0.42, 0.12)]
    for i in range(12):
        var block_x := float((i % 8) - 4) * ROAD_STEP + 13.0
        var block_z := float((i / 8) - 1) * ROAD_STEP + 13.0
        var side := -1.0 if i % 2 == 0 else 1.0
        _spawn_pedestrian(Vector3(block_x + side * 3.0, 0.0, block_z), clothes[i % clothes.size()])

func _build_city() -> void:
    # A clear central spawn plaza prevents the player from starting inside a building.
    _add_box(Vector3(CITY_LIMIT * 2.0, 0.5, CITY_LIMIT * 2.0), Vector3(0, -0.3, 0), Color(0.19, 0.22, 0.23), true)
    _add_box(Vector3(34, 0.12, 34), Vector3(0, 0.015, 0), Color(0.25, 0.29, 0.31), false)
    _build_roads()
    var colors: Array[Color] = [
        Color(0.22, 0.29, 0.36), Color(0.38, 0.32, 0.27),
        Color(0.19, 0.27, 0.34), Color(0.38, 0.41, 0.43),
        Color(0.29, 0.23, 0.22), Color(0.2, 0.25, 0.3),
        Color(0.34, 0.36, 0.35), Color(0.25, 0.31, 0.34)
    ]
    var index := 0
    # 8 x 8 blocks between nine wide roads: a much larger continuous city.
    for x in range(-4, 4):
        for z in range(-4, 4):
            var cx := float(x) * ROAD_STEP + ROAD_STEP * 0.5
            var cz := float(z) * ROAD_STEP + ROAD_STEP * 0.5
            var h := 18.0 + float(posmod(index * 13, 6)) * 5.0
            if (x + z) % 4 == 0:
                h += 14.0
            _add_building(Vector3(cx, 0, cz), h, colors[index % colors.size()], index)
            index += 1
    _build_park(Vector3(168, 0, 168))
    _build_street_lamps()

func _build_region_town(center: Vector3, palette: Array[Color], count: int, spacing: float, base_height: float) -> void:
    for i in range(count):
        var col := float((i % 3) - 1)
        var row := float((i / 3) - 1)
        var h := base_height + float(posmod(i * 7, 4)) * 2.8
        var p := center + Vector3(col * spacing, 0, row * spacing)
        _add_building(p, h, palette[i % palette.size()], i)

func _build_san_andreas_regions() -> void:
    # Broad countryside regions around the original downtown, linked by long highways.
    var grass := _material(Color(0.20, 0.30, 0.16), 0.0, 1.0)
    var desert := _material(Color(0.53, 0.39, 0.22), 0.0, 1.0)
    var scrub := _material(Color(0.30, 0.34, 0.20), 0.0, 1.0)
    var coast := _material(Color(0.055, 0.20, 0.28), 0.0, 0.45)
    _add_box(Vector3(420, 0.12, 340), Vector3(0, -0.015, -420), Color(0.20, 0.31, 0.17), false)
    _add_box(Vector3(390, 0.12, 330), Vector3(420, -0.012, 0), Color(0.52, 0.39, 0.23), false)
    _add_box(Vector3(390, 0.12, 330), Vector3(-420, -0.01, 0), Color(0.19, 0.29, 0.17), false)
    _add_box(Vector3(420, 0.12, 300), Vector3(0, -0.008, 420), Color(0.27, 0.32, 0.20), false)
    # Coastline and sea on the far western edge.
    _add_box(Vector3(170, 0.08, 1160), Vector3(-535, -0.045, 0), Color(0.045, 0.17, 0.25), false)
    _add_box(Vector3(35, 0.14, 1160), Vector3(-430, 0.015, 0), Color(0.68, 0.57, 0.39), false)
    # Highways connect downtown to three smaller districts.
    var highway := Color(0.055, 0.062, 0.065)
    for z in [-420.0, 420.0]:
        _add_box(Vector3(900, 0.16, 13), Vector3(0, 0.045, z), highway, false)
        for x in range(-8, 9):
            _add_box(Vector3(8, 0.025, 0.22), Vector3(float(x) * 48.0, 0.14, z), Color(0.9, 0.82, 0.61), false)
    for x in [-420.0, 420.0]:
        _add_box(Vector3(13, 0.16, 900), Vector3(x, 0.045, 0), highway, false)
    var urban: Array[Color] = [Color(0.42,0.36,0.29), Color(0.30,0.34,0.36), Color(0.48,0.42,0.32), Color(0.24,0.29,0.31)]
    _build_region_town(Vector3(-390, 0, 0), urban, 6, 27.0, 10.0)
    _build_region_town(Vector3(390, 0, 0), [Color(0.55,0.43,0.27), Color(0.43,0.36,0.28), Color(0.64,0.52,0.34)], 6, 27.0, 9.0)
    _build_region_town(Vector3(0, 0, -390), [Color(0.30,0.39,0.30), Color(0.42,0.43,0.34), Color(0.28,0.34,0.30)], 6, 27.0, 8.0)
    # Desert mesas and green rolling hills, kept low-poly for mobile performance.
    for i in range(9):
        var hill := MeshInstance3D.new()
        var hill_mesh := SphereMesh.new()
        hill_mesh.radius = 1.0
        hill_mesh.height = 2.0
        hill.mesh = hill_mesh
        hill.position = Vector3(300.0 + float(i % 3) * 115.0, 12.0, 250.0 + float(i / 3) * 105.0)
        hill.scale = Vector3(58.0, 20.0 + float(i % 3) * 5.0, 46.0)
        hill.material_override = desert
        hill.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
        hill.visibility_range_end = WORLD_DRAW_DISTANCE
        add_child(hill)
    for i in range(8):
        var hill := MeshInstance3D.new()
        var hill_mesh := SphereMesh.new()
        hill_mesh.radius = 1.0
        hill_mesh.height = 2.0
        hill.mesh = hill_mesh
        hill.position = Vector3(-250.0 - float(i % 3) * 90.0, 9.0, -260.0 - float(i / 3) * 100.0)
        hill.scale = Vector3(48.0, 16.0, 55.0)
        hill.material_override = grass
        hill.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
        hill.visibility_range_end = WORLD_DRAW_DISTANCE
        add_child(hill)
    # Farm plots, roadside trees and a small gas-station-style landmark.
    for i in range(12):
        var p := Vector3(-250.0 + float(i % 4) * 62.0, 0.1, -470.0 + float(i / 4) * 58.0)
        _add_box(Vector3(34, 0.08, 28), p, Color(0.32, 0.27, 0.15), false)
        _add_tree(p + Vector3(-12, 0, -12))
    _add_box(Vector3(24, 5, 16), Vector3(430, 2.5, 170), Color(0.55, 0.48, 0.35), true)
    _add_box(Vector3(28, 0.35, 20), Vector3(430, 5.15, 170), Color(0.72, 0.12, 0.07), false)
    _add_box(Vector3(4, 7, 4), Vector3(420, 3.5, 170), Color(0.82, 0.75, 0.57), false)
    # A bridge crossing the western coastal inlet.
    _add_box(Vector3(150, 1.0, 18), Vector3(-440, 2.0, 0), Color(0.36, 0.38, 0.39), false)
    for side in [-1.0, 1.0]:
        _add_box(Vector3(150, 1.3, 0.45), Vector3(-440, 3.0, side * 8.5), Color(0.48, 0.50, 0.51), false)


func _build_starting_view() -> void:
    # Strongly visible landmarks directly in front of the initial third-person camera.
    _add_box(Vector3(18, 24, 18), Vector3(0, 12, -42), Color(0.34, 0.39, 0.45), true, null, 0.12, 0.82)
    _add_box(Vector3(2.0, 18, 18.2), Vector3(-5.0, 9, -32.8), Color(0.08, 0.16, 0.22), false)
    _add_box(Vector3(2.0, 18, 18.2), Vector3(5.0, 9, -32.8), Color(0.08, 0.16, 0.22), false)
    _add_box(Vector3(22, 0.16, 12), Vector3(0, 0.08, -22), Color(0.045, 0.052, 0.06), false)
    _add_box(Vector3(1.0, 0.025, 10), Vector3(0, 0.18, -22), Color(0.95, 0.82, 0.52), false)
    _add_box(Vector3(12, 0.12, 12), Vector3(0, 0.02, 10), Color(0.25, 0.29, 0.31), false)
