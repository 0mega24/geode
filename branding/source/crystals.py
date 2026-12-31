"""The logo and the crystals of the banner as 3D models. Needs Blender 5.2:

    nice blender -b --factory-startup -P crystals.py -- OUT [SHAPE...] [--draft] [--files]

cracked-glow is the logo: OUT gets the smooth picture (1024) and the pixels (64, 32, 16). The two small ones come from
a model with fewer crystals. row is the crystals of the banner: 1280 x 320 and 320 x 80.
--files writes the .blend instead, each crystal an object of its own (and the logo as numbers in a .json).
"""

import bpy, bmesh, json, math, random, sys
import numpy as np
from mathutils import Matrix, Vector, noise

args = sys.argv[sys.argv.index("--") + 1 :]
OUT, DRAFT = args[0], "--draft" in args
SHAPES = [a for a in args[1:] if not a.startswith("--")] or ["cracked-glow", "row"]
SIZE = 512 if DRAFT else 1024


def linear(text):
    return [
        ((c / 12.92) if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4)
        for c in (int(text[i : i + 2], 16) / 255 for i in (1, 3, 5))
    ]


def material(name, color, rough=0.8, **more):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    p = m.node_tree.nodes["Principled BSDF"]
    p.inputs["Base Color"].default_value = (*linear(color), 1)
    p.inputs["Roughness"].default_value = rough
    for key, value in more.items():
        p.inputs[key.replace("_", " ")].default_value = value
    return m


def crystal_material(own):
    """The colour is strongest towards the tip, as in amethyst, with a little light of its own so that the hollow does not go black."""
    m = material("crystal", "#8447dd", 0.34, Coat_Weight=0.15, Emission_Strength=own)
    t = m.node_tree
    p = t.nodes["Principled BSDF"]
    at = t.nodes.new("ShaderNodeAttribute")
    at.attribute_name = "height"
    ramp = t.nodes.new("ShaderNodeValToRGB")
    e = ramp.color_ramp.elements
    for i, (where, color) in enumerate([(0, "#2f1260"), (0.4, "#6327c4"), (0.72, "#8f4bf2"), (1, "#d3b0ff")]):
        x = e[i] if i < 2 else e.new(where)
        x.position = where
        x.color = (*linear(color), 1)
    t.links.new(at.outputs["Fac"], ramp.inputs["Fac"])
    for s in ("Base Color", "Emission Color"):
        t.links.new(ramp.outputs["Color"], p.inputs[s])
    return m


def mesh(name, points, faces, mats, which, height=None):
    me = bpy.data.meshes.new(name)
    me.from_pydata(points, [], faces)
    for m in mats:
        me.materials.append(m)
    me.polygons.foreach_set("material_index", which)
    if height is not None:
        me.attributes.new("height", "FLOAT", "POINT").data.foreach_set("value", height)
    ob = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(ob)
    return ob


RHO = math.atan(1.1001 * 2 / math.sqrt(3))  # how far a tip face of quartz tilts, from its c/a of 5.4053 / 4.9133


def clip(faces, normal, far):
    """A closed convex body, as lists of points, without all that lies beyond the plane; the hole gets a face of its own."""
    out, cut = [], []
    for f in faces:
        keep = []
        for p, q in zip(f, f[1:] + f[:1]):
            a, b = p.dot(normal) - far, q.dot(normal) - far
            if a <= 0:
                keep.append(p)
            if a * b < 0:
                x = p.lerp(q, a / (a - b))
                keep.append(x)
                cut.append(x)
        if len(keep) > 2:
            out.append(keep)
    if cut:
        middle = sum(cut, Vector()) / len(cut)
        side = normal.orthogonal().normalized()
        up = normal.cross(side)
        lid = []
        for p in sorted(cut, key=lambda p: math.atan2((p - middle).dot(up), (p - middle).dot(side))):
            if not lid or (p - lid[-1]).length > 1e-6:
                lid.append(p)
        if len(lid) > 1 and (lid[0] - lid[-1]).length <= 1e-6:
            lid.pop()
        if len(lid) > 2:
            out.append(lid)
    return out


def quartz(length, wide, sides, tips):
    """One crystal from its planes: six sides at 60 degrees, three large and three small tip faces. The sizes differ, the angles never do."""
    w = Vector((wide, wide, length)) * 3
    corner = lambda x, y, z: Vector((x * w.x, y * w.y, z * w.z))
    faces = [
        [corner(*c) for c in f]
        for f in (
            ((-1, -1, 0), (-1, 1, 0), (1, 1, 0), (1, -1, 0)),
            ((-1, -1, 1), (1, -1, 1), (1, 1, 1), (-1, 1, 1)),
            ((-1, -1, 0), (1, -1, 0), (1, -1, 1), (-1, -1, 1)),
            ((1, -1, 0), (1, 1, 0), (1, 1, 1), (1, -1, 1)),
            ((1, 1, 0), (-1, 1, 0), (-1, 1, 1), (1, 1, 1)),
            ((-1, 1, 0), (-1, -1, 0), (-1, -1, 1), (-1, 1, 1)),
        )
    ]
    for k in range(6):
        faces = clip(faces, Vector((math.cos(k * math.pi / 3), math.sin(k * math.pi / 3), 0)), wide * sides[k])
    for k in range(6):
        n = Vector(
            (math.cos(k * math.pi / 3) * math.sin(RHO), math.sin(k * math.pi / 3) * math.sin(RHO), math.cos(RHO))
        )
        faces = clip(faces, n, length * math.cos(RHO) + wide * tips[k])
    return faces


def area(f):
    return sum(((p - f[0]).cross(q - f[0]) for p, q in zip(f[1:], f[2:])), Vector()).length / 2


def apart(a, b):
    """The room between two convex bodies (points, face normals, edge directions); below zero they are in each other."""
    axes = np.concatenate([a[1], b[1], np.cross(a[2][:, None], b[2][None]).reshape(-1, 3)])
    size = np.linalg.norm(axes, axis=1)
    axes = axes[size > 1e-6] / size[size > 1e-6, None]
    p, q = a[0] @ axes.T, b[0] @ axes.T
    return np.maximum(p.min(0) - q.max(0), q.min(0) - p.max(0)).max()


def solid(faces):
    points = np.array([p for f in faces for p in f])
    normals = np.array([(f[1] - f[0]).cross(f[2] - f[0]).normalized() for f in faces])
    edges = np.array([(q - p).normalized() for f in faces for p, q in zip(f, f[1:] + f[:1]) if (q - p).length > 1e-6])
    _, one = np.unique(np.abs(edges.round(3)), axis=0, return_index=True)
    return points, normals, edges[one]


DEEP = 0.74


class Stone:
    """A rock with flat facets, sawn or broken open. The cut looks to +Z; [planes] say where, as (height, slope x, slope y)."""

    def __init__(self, planes, seed):
        self.planes, rng, m = planes, random.Random(seed), bmesh.new()
        for i in range(ROCK):
            z = 1 - 2 * (i + 0.5) / ROCK
            a = i * 2.39996 + rng.uniform(-0.25, 0.25)
            v = Vector((math.sqrt(1 - z * z) * math.cos(a), math.sqrt(1 - z * z) * math.sin(a), z))
            m.verts.new(
                v
                * (1 + 0.15 * noise.noise(v * 1.5 + Vector((seed, 0, 0))) + rng.uniform(-0.014, 0.014))
                * Vector((1.03, 0.97, 1.08)).dot(Vector([abs(c) ** 2 for c in v]))
            )
        bmesh.ops.convex_hull(m, input=m.verts)
        bmesh.ops.delete(m, geom=[v for v in m.verts if not v.link_faces], context="VERTS")
        bmesh.ops.dissolve_limit(m, angle_limit=math.radians(4), verts=m.verts, edges=m.edges)
        for h, x, y in planes:
            n = Vector((-x, -y, 1))
            got = bmesh.ops.bisect_plane(
                m, geom=[*m.verts, *m.edges, *m.faces], plane_co=(0, 0, h), plane_no=n, clear_outer=True
            )
            bmesh.ops.holes_fill(m, edges=[e for e in m.edges if e.is_boundary])
        m.faces.ensure_lookup_table()
        on = lambda f: all(abs(v.co.z - self.top(v.co)) < 1e-4 for v in f.verts)
        bmesh.ops.delete(m, geom=[f for f in m.faces if on(f)], context="FACES")
        bmesh.ops.delete(m, geom=[e for e in m.edges if not e.link_faces], context="EDGES")
        long = [e for e in m.edges if e.is_boundary and e.calc_length() > 0.16]
        for e in long:
            bmesh.ops.subdivide_edges(m, edges=[e], cuts=int(e.calc_length() / 0.11))
        bmesh.ops.remove_doubles(m, verts=[v for v in m.verts if v.is_boundary], dist=0.03)
        for v in m.verts:
            if v.is_boundary:
                v.co.z = self.top(v.co)
        edge = next(e for e in m.edges if e.is_boundary)
        start = v = edge.verts[0]
        loop = []
        while True:
            loop.append(v)
            v = edge.other_vert(v)
            if v is start:
                break
            edge = next(e for e in v.link_edges if e.is_boundary and e is not edge)
        if sum(p.co.x * q.co.y - q.co.x * p.co.y for p, q in zip(loop, loop[1:] + loop[:1])) < 0:
            loop.reverse()
        self.outline = [v.co.copy() for v in loop]
        self.inner = None
        ring, line = loop, [v.co.xy.copy() for v in loop]
        for v in loop:
            v.co.z -= 0.012

        def join(points, kind):
            nonlocal ring
            new = [m.verts.new(p) for p in points]
            for i in range(len(new)):
                n = (i + 1) % len(new)
                m.faces.new((ring[i], ring[n], new[n], new[i])).material_index = kind
            ring = new

        for wide, kind in BANDS:
            line = self.inset(line, wide, seed + kind)
            join([(*p, self.top(p)) for p in line], kind)
        self.inner = line
        middle = sum(line, Vector((0, 0))) / len(line)
        self.middle = middle
        for i in range(1, 13):  # rough, as a bed of crystals too small to draw
            t = i / 13 * math.pi / 2
            low = 0.035 * min(1, i / 3) * math.cos(t) ** 0.5
            join(
                [
                    self.wall_at(p, t)
                    - Vector((*(p - middle).normalized() * -math.cos(t), -math.sin(t))) * rng.uniform(-low, low * 0.3)
                    for p in line
                ],
                5,
            )
        m.faces.new(ring).material_index = 5
        bmesh.ops.recalc_face_normals(m, faces=m.faces)
        self.mesh = m

    def top(self, p):
        return min(h + x * p[0] + y * p[1] for h, x, y in self.planes)

    def inset(self, line, wide, seed):
        """The line moved inward by [wide], and a little rounder each time, as layers of agate get."""
        n, out = len(line), []
        for i, p in enumerate(line):
            along = (line[(i + 1) % n] - line[i - 1]).normalized()
            far = wide * (1 + 0.30 * noise.noise(Vector((p.x * 2, p.y * 2, seed))))
            out.append(p + Vector((-along.y, along.x)) * far)
        return [p * 0.5 + (out[i - 1] + out[(i + 1) % n]) * 0.25 for i, p in enumerate(out)]

    def wall_at(self, p, t):
        flat = self.middle + (p - self.middle) * math.cos(t)
        s = math.sin(t)
        return Vector((*flat, self.top(p) * (1 - s) + self.top(self.middle) * s - DEEP * s))

    def wall(self, a, t):
        """The point of the hollow in the direction [a], [t] of the way down, and which way is off the wall there."""
        n = len(self.inner)
        at = min(
            range(n),
            key=lambda i: abs((math.atan2(*(self.inner[i] - self.middle).yx) - a + math.pi) % (2 * math.pi) - math.pi),
        )
        p = self.inner[at]
        d = Vector((math.cos(a), math.sin(a))) * (p - self.middle).length
        root = self.wall_at(self.middle + d, t)
        r = d.length
        flat = root.xy - self.middle
        return root, Vector((*(-flat / r**2), math.sin(t) / DEEP)).normalized()

    def holds(self, points):
        """Below the cut and off the pale edge."""
        n = len(self.inner)
        for p in points:
            if p.z > self.top(p) - 0.015:
                return False
            if p.z > self.top(p) - 0.30 and any(
                (b - a).x * (p.y - a.y) - (b - a).y * (p.x - a.x) < 0.012 * (b - a).length
                for a, b in zip(self.inner, self.inner[1:] + self.inner[:1])
            ):
                return False
        return True


ROCK = 120
BANDS = [
    (0.016, 0),
    (0.070, 0),
    (0.020, 1),
    (0.030, 2),
    (0.042, 3),
    (0.024, 4),
]  # cut rock, dark skin, white, agate, root of the amethyst


def crystals(stone, seed, mat, plan):
    """Large ones first, each straight off the wall; one that touches another or the edge gets shorter. [plan] says which."""
    rng, made, bodies = random.Random(seed), [], []

    def place(a, t, length, wide, tilt, must):
        root, way = stone.wall(a, t)
        way = (way + Vector((*tilt, 0))).normalized()
        root -= way * 0.05
        turn = rng.random() * 60
        sides = [rng.uniform(0.88, 1.12) for _ in range(6)]
        tips = [rng.uniform(-0.06, 0.02) if k % 2 == 0 else rng.uniform(0.16, 0.34) for k in range(6)]
        frame = way.to_track_quat("Z", "Y").to_matrix().to_4x4() @ Matrix.Rotation(math.radians(turn), 4, "Z")
        frame.translation = root
        for _ in range(26 if must else 1):
            faces = quartz(length, wide, sides, tips)
            if len(faces) != 13 or min(area(f) for f in faces) < 0.02 * wide * wide:
                tips = [x * 0.7 for x in tips]
                continue
            placed = [[frame @ p for p in f] for f in faces]
            body = solid(placed)
            reach = np.linalg.norm(body[0] - body[0].mean(0), axis=1).max()
            near = [b for b, m, r in bodies if np.linalg.norm(m - body[0].mean(0)) < r + reach]
            if (
                all(p.z < stone.top(p) - 0.02 for f in placed for p in f)
                and stone.holds([p for f in placed for p in f if (frame.inverted() @ p).z > 0.08])
                and all(apart(body, b) > 0.004 for b in near)
            ):
                bodies.append((body, body[0].mean(0), reach))
                made.append(
                    build(f"crystal {len(made) + 1}", faces, mat, length, frame, 1 if must is not False else 0.55)
                )
                made[-1]["numbers"] = dict(
                    frame=[c for row in frame for c in row],
                    off=list(stone.wall(a, t)[1]),
                    length=length,
                    wide=wide,
                    sides=sides,
                    tips=tips,
                    bright=1 if must is not False else 0.55,
                )
                return True
            length *= 0.95
            wide *= 0.985
        assert not must, f"no room for the crystal at {a}, {t}"

    plan(place, rng)
    return made


def hollow(simple):
    """The large ones, and small ones where there is room. [simple] keeps only three, wider, for small pictures."""

    def plan(place, rng):
        for a, t, length, wide, tilt in LARGE[: 3 if simple else 9]:
            place(math.radians(a), t, length, wide * (1.25 if simple else 1), tilt, True)
        if simple:
            return
        for count, length, wide in ((260, 0.27, 0.078), (420, 0.20, 0.058), (700, 0.13, 0.042)):
            for _ in range(count):
                a, t = rng.uniform(0, 2 * math.pi), math.asin(rng.uniform(0.15, 0.97))
                place(
                    a,
                    t,
                    length * rng.uniform(0.8, 1.25),
                    wide * rng.uniform(0.85, 1.15),
                    (rng.uniform(-0.12, 0.12), rng.uniform(-0.12, 0.12)),
                    False,
                )

    return plan


class Bed:
    """Flat ground, for the row of crystals in the banner."""

    def wall(self, x, y):
        return Vector((x, y, 0)), Vector((0, 0, 1))

    def top(self, p):
        return 99

    def holds(self, points):
        return True


def row(place, rng):
    """Low at the left, where the name stands, and high at the right."""
    high = lambda x: 0.22 + 1.15 * max(0, min(1, (x + 0.6) / 4)) ** 1.3
    for front, count, share, wide in ((True, 90, 1, 0.15), (True, 260, 0.55, 0.10), (False, 900, 0.34, 0.065)):
        for _ in range(count):
            x, y = rng.uniform(-4.4, 4.4), rng.uniform(-0.55, 0.9)
            size = high(x) * share * rng.uniform(0.65, 1.15)
            place(
                x,
                y,
                size,
                min(wide, size * 0.24) * rng.uniform(0.85, 1.15),
                (rng.uniform(-0.32, 0.32), rng.uniform(-0.25, 0.05)),
                None if front else False,
            )


LARGE = [
    (-88, 0.72, 1.05, 0.150, (0.03, 0.95)),
    (-150, 0.60, 0.70, 0.112, (-0.10, 0.62)),
    (-28, 0.60, 0.62, 0.108, (0.14, 0.60)),
    (-118, 0.32, 0.42, 0.090, (0, 0.20)),
    (-60, 0.32, 0.38, 0.086, (0, 0.20)),
    (172, 0.46, 0.40, 0.080, (0.10, 0.16)),
    (8, 0.46, 0.40, 0.080, (-0.10, 0.16)),
]


def build(name, faces, mat, length, frame, bright):
    m = bmesh.new()
    for f in faces:
        m.faces.new([m.verts.new(p) for p in f])
    bmesh.ops.remove_doubles(m, verts=m.verts, dist=1e-5)
    bmesh.ops.recalc_face_normals(m, faces=m.faces)
    closed(m, name)
    me = bpy.data.meshes.new(name)
    m.to_mesh(me)
    me.materials.append(mat)
    me.attributes.new("height", "FLOAT", "POINT").data.foreach_set(
        "value", [bright * min(1, v.co.z / length) for v in me.vertices]
    )
    ob = bpy.data.objects.new(name, me)
    ob.matrix_world = frame
    bpy.context.collection.objects.link(ob)
    b = ob.modifiers.new("edge", "BEVEL")
    b.width, b.segments, b.limit_method = 0.0045, 1, "ANGLE"
    return ob


def closed(m, name):
    assert all(len(e.link_faces) == 2 for e in m.edges), f"{name} is not closed"
    assert all(f.calc_area() > 1e-7 for f in m.faces), f"{name} has an empty face"


def check(stone, made):
    """What must be true of the model, measured on the finished meshes."""
    bodies = []
    for o in made:
        n = [p.normal for p in o.data.polygons]
        tip = [v for v in n if 0.1 < v.z < 0.95]
        side = [v for v in n if abs(v.z) < 0.01]
        assert len(side) == 6 and len(tip) == 6, f"{o.name}: {len(side)} sides, {len(tip)} tip faces"
        assert all(abs(90 - math.degrees(v.angle(Vector((0, 0, 1)))) - 38.21) < 0.1 for v in tip), (
            f"{o.name}: wrong tip"
        )
        turns = sorted(math.degrees(math.atan2(v.y, v.x)) % 360 for v in side)
        assert all(abs(q - p - 60) < 0.1 for p, q in zip(turns, turns[1:])), f"{o.name}: wrong sides"
        bodies.append(solid([[o.matrix_world @ o.data.vertices[i].co for i in p.vertices] for p in o.data.polygons]))
    room = min(apart(a, b) for i, a in enumerate(bodies) for b in bodies[:i])
    assert room > 0, f"crystals touch: {room}"
    print(f"CHECK ok: {len(made)} crystals, closest two are {room:.4f} apart, tips 38.2 degrees")


def light(where, power, size, color):
    d = bpy.data.lights.new("light", "AREA")
    d.energy, d.size, d.color = power, size, color
    o = bpy.data.objects.new("light", d)
    o.location = where
    o.rotation_euler = (-Vector(where)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(o)


CUT = {
    "open": [(0.10, 0, 0)],
    "cracked": [(0.54, 0.16, 0.34), (0.60, -0.42, 0.04), (0.60, 0.26, -0.38)],
}  # sawn flat, or broken along three planes


def scene(shape, simple, glow, name, picture=True):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.render.engine = "CYCLES"
    s.cycles.device = "CPU"
    s.cycles.samples = 48 if DRAFT else 110
    s.cycles.use_denoising = True
    s.render.resolution_x = s.render.resolution_y = 512 if simple else SIZE
    s.render.film_transparent = True
    s.view_settings.view_transform = "Standard"
    s.world = bpy.data.worlds.new("w")
    s.world.use_nodes = True
    s.world.node_tree.nodes["Background"].inputs[0].default_value = (0.30, 0.27, 0.42, 1)
    s.world.node_tree.nodes["Background"].inputs[1].default_value = 0.42
    mats = [
        material("stone", "#938d9f", 0.95),
        material("dark", "#4d475a", 0.95),
        material("rim", "#efe4ff", 0.45),
        material("band", "#a77be8", 0.4),
        material("root", "#4a2391", 0.5),
        material(
            "hollow", "#2c1356", 1, Specular_IOR_Level=0, Emission_Color=(*linear("#2f1259"), 1), Emission_Strength=0.15
        ),
    ]
    gem = crystal_material(0.34 if glow else 0.12)
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    cam.data.sensor_fit = "HORIZONTAL"
    bpy.context.collection.objects.link(cam)
    s.camera = cam
    rock = Stone(CUT[shape], 4)
    closed(rock.mesh, "stone")
    me = bpy.data.meshes.new("stone")
    rock.mesh.to_mesh(me)
    for m in mats:
        me.materials.append(m)
    body = bpy.data.objects.new("stone", me)
    bpy.context.collection.objects.link(body)
    made = crystals(rock, 11, gem, hollow(simple))
    check(rock, made)
    parts = [body, *made]
    cut = rock.top(rock.middle)
    turn = Matrix.Rotation(math.radians(-27), 4, "Z") @ Matrix.Rotation(math.radians(90 - 30), 4, "X")
    for p in parts:
        p.matrix_world = turn @ p.matrix_world
    way = Vector((0, -1, 0))
    if glow:
        lamp = bpy.data.lights.new("lamp", "POINT")
        lamp.energy, lamp.color, lamp.shadow_soft_size = 11, (0.55, 0.25, 1), 0.10
        o = bpy.data.objects.new("lamp", lamp)
        o.location = turn @ Vector((0, 0.05, cut + 0.12))
        bpy.context.collection.objects.link(o)
    cam.location = way.normalized() * 5
    cam.rotation_euler = (-way).to_track_quat("-Z", "Y").to_euler()
    right = way.cross(Vector((0, 0, 1))).normalized() * -1
    w = way.normalized()
    at = lambda x, up, near: tuple(right * x + Vector((0, 0, up)) + w * near)
    light(at(-4.2, 3.2, 2.2), 520, 1.0, (1, 0.97, 0.92))
    light(at(3.4, 0.5, 2), 60, 3, (0.70, 0.62, 1))
    light(at(2.2, 2.6, -3), 260, 1.5, (0.80, 0.72, 1))
    fit(s, cam)
    s.render.filepath = f"{OUT}/{name}.png"
    if picture:
        bpy.ops.render.render(write_still=True)


def save(name):
    bpy.context.scene.render.filepath = f"//{name}.png"  # no folder of this PC in the file
    bpy.ops.wm.save_as_mainfile(filepath=f"{OUT}/{name}.blend", compress=True)


def banner(name):
    scene("cracked", True, True, name, False)
    s = bpy.context.scene
    for o in [o for o in s.objects if o.type == "MESH" or o.name.startswith("lamp")]:
        bpy.data.objects.remove(o)
    bed = Bed()
    check(bed, crystals(bed, 5, bpy.data.materials["crystal"], row))
    s.render.resolution_x, s.render.resolution_y = 1280, 320
    cam = s.camera
    cam.location = (0, -9, 1.5)
    cam.rotation_euler = (math.radians(86.5), 0, 0)
    cam.data.shift_x = 0
    cam.data.angle = 2 * math.atan(4 / 9)
    cam.data.shift_y = -0.02
    for x, power in ((-2.5, 25), (0.5, 50), (2.8, 90)):
        d = bpy.data.lights.new("lamp", "POINT")
        d.energy, d.color, d.shadow_soft_size = power, (0.55, 0.25, 1), 0.3
        o = bpy.data.objects.new("lamp", d)
        o.location = (x, -1.6, 0.5)
        bpy.context.collection.objects.link(o)
    s.render.filepath = f"{OUT}/{name}.png"
    if "--files" in args:
        save(name)
    else:
        bpy.ops.render.render(write_still=True)
        pixels(name, 320, name)


def fit(s, cam):
    """A lens with real perspective, aimed so that the stone fills the picture; one part in 32 stays free for the outline."""
    bpy.context.view_layer.update()
    back = cam.matrix_world.inverted()
    p = np.array([back @ (o.matrix_world @ v.co) for o in s.objects if o.type == "MESH" for v in o.data.vertices])
    p = p[:, :2] / -p[:, 2:]
    low, high = p.min(0), p.max(0)
    wide = float((high - low).max()) * 32 / 29.4
    cam.data.angle = 2 * math.atan(wide / 2)
    cam.data.shift_x, cam.data.shift_y = ((low + high) / 2 / wide).tolist()


PALETTE = [
    "#2b2637",
    "#454052",
    "#625c70",
    "#827c90",
    "#a39eae",
    "#c6c2ce",
    "#e4e1ea",
    "#220d42",
    "#3a1a6b",
    "#5526a0",
    "#7239cf",
    "#9257ea",
    "#b181fb",
    "#cdaaff",
    "#e6d4ff",
    "#faf5ff",
]
GREYS = 7
OUTLINE = "#1d1628"


def lab(rgb):
    m = np.array([[0.4122, 0.5363, 0.0515], [0.2119, 0.6807, 0.1074], [0.0883, 0.2817, 0.6300]])
    q = np.array([[0.2105, 0.7936, -0.0041], [1.978, -2.4286, 0.4506], [0.0259, 0.7828, -0.8087]])
    return np.cbrt(np.clip(rgb, 0, None) @ m.T) @ q.T


def pixels(shape, size, source):
    img = bpy.data.images.load(f"{OUT}/{source}.png")
    big, tall = img.size
    a = np.array(img.pixels[:]).reshape(tall, big, 4)
    rgb = np.where(a[..., :3] <= 0.04045, a[..., :3] / 12.92, ((a[..., :3] + 0.055) / 1.055) ** 2.4)
    k = big // size
    rows = tall // k
    small = lambda x: x.reshape(rows, k, size, k, -1).mean((1, 3))
    vivid = np.hypot(*np.moveaxis(lab(rgb)[..., 1:], -1, 0)) > 0.07
    violet = small((vivid & (a[..., 3] > 0.5))[..., None].astype(float))[..., 0] > 0.35
    alpha = small(a[..., 3:])[..., 0]
    color = small(rgb * a[..., 3:]) / np.maximum(alpha, 1e-4)[..., None]
    full = alpha > 0.5
    look = lab(color)
    mean = look[full].mean(0)
    look[..., 0] = mean[0] + (look[..., 0] - mean[0]) * (1.12 if size == 64 else 1.25)
    pal = np.array([linear(c) for c in PALETTE])
    near = ((look[..., None, :] - lab(pal)) ** 2 * [1, 2.2, 2.2]).sum(-1)
    near[..., :GREYS] += np.where(violet, 9, 0)[..., None]
    near = near.argmin(-1)
    for y in range(1, rows - 1):
        for x in range(1, size - 1):
            by = [near[y + b, x + a] for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)) if full[y + b, x + a]]
            if size > 16 and full[y, x] and by and min(abs(near[y, x] - i) for i in by) > 1:
                near[y, x] = max(by, key=by.count)
    out = np.zeros((rows, size, 4))
    srgb = lambda c: np.array([int(c[i : i + 2], 16) / 255 for i in (1, 3, 5)])
    out[full] = np.concatenate([np.array([srgb(c) for c in PALETTE])[near[full]], np.ones((full.sum(), 1))], 1)
    p = np.pad(full, 1)
    edge = (p[:-2, 1:-1] | p[2:, 1:-1] | p[1:-1, :-2] | p[1:-1, 2:]) & ~full
    out[edge] = [*srgb(OUTLINE), 1]
    new = bpy.data.images.new("p", size, rows, alpha=True)
    new.pixels = out.ravel().tolist()
    new.filepath_raw = f"{OUT}/{shape}-{size}.png"
    new.file_format = "PNG"
    new.save()


def viewer(name):
    """The same model for the page in view/: the stone as it is, the crystals as numbers."""
    me = bpy.data.objects["stone"].data
    short = lambda v: [round(x, 5) for x in v] if hasattr(v, "__len__") else round(v, 5)
    made = sorted((o for o in bpy.data.objects if "numbers" in o), key=lambda o: int(o.name.split()[-1]))
    data = dict(
        points=[short(v.co) for v in me.vertices],
        faces=[[p.material_index, *p.vertices] for p in me.polygons],
        large=len(LARGE),
        crystals=[{k: short(v) for k, v in o["numbers"].items()} for o in made],
    )
    open(f"{OUT}/{name}.json", "w").write(json.dumps(data, separators=(",", ":")))


for name in SHAPES:
    if name == "row":
        banner(name)
        continue
    shape, _, glow = name.partition("-")
    if "--files" in args:
        scene(shape, False, glow, name, False)
        viewer(name)
        save(name)
        continue
    scene(shape, False, glow, name)
    pixels(name, 64, name)
    scene(shape, True, glow, name + "-simple")
    for size in (32, 16):
        pixels(name, size, name + "-simple")
