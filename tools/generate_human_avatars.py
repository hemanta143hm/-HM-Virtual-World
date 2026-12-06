#!/usr/bin/env python3
"""
Generates rigged, smooth-normal, multi-material glTF 2.0 binary (.glb) humanoid
avatars (Male & Female, LOD0 & LOD1) and 6 modular hairstyle .glb assets for
HM World Android.

Note: Blender is not installed in the build container, so these assets are
procedurally sculpted in Python using anatomical cross-section lofting,
per-part smooth normals, 19-bone humanoid hierarchy, inverse bind matrices,
dual-bone JOINTS_0/WEIGHTS_0 skinning, and embedded Idle/Walk animations.
"""

import json
import math
import os
import struct
from typing import Dict, List, Tuple

OUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app",
    "src",
    "main",
    "assets",
    "models",
)

# 19-bone humanoid hierarchy: (name, parent_index, local_translation)
# Facing +Z, +Y up, +X anatomical left, feet sole at y = 0.0
def make_skeleton(gender: str) -> List[Tuple[str, int, Tuple[float, float, float]]]:
    is_fem = gender == "FEMALE"
    hip_x = 0.098 if is_fem else 0.095
    sh_x = 0.088 if is_fem else 0.118
    return [
        ("hips", -1, (0.0, 0.88, 0.0)),           # 0
        ("spine", 0, (0.0, 0.14, 0.0)),           # 1  world y=1.02
        ("chest", 1, (0.0, 0.19, 0.0)),           # 2  world y=1.21
        ("neck", 2, (0.0, 0.22, 0.0)),            # 3  world y=1.43
        ("head", 3, (0.0, 0.09, 0.0)),            # 4  world y=1.52
        ("shoulderL", 2, (0.065, 0.165, 0.0)),    # 5
        ("upperArmL", 5, (sh_x, 0.0, 0.0)),       # 6  world x=0.153/0.183, y=1.375
        ("forearmL", 6, (0.0, -0.255, 0.0)),      # 7  world y=1.12
        ("handL", 7, (0.0, -0.235, 0.0)),         # 8  world y=0.885
        ("shoulderR", 2, (-0.065, 0.165, 0.0)),   # 9
        ("upperArmR", 9, (-sh_x, 0.0, 0.0)),      # 10
        ("forearmR", 10, (0.0, -0.255, 0.0)),     # 11
        ("handR", 11, (0.0, -0.235, 0.0)),        # 12
        ("thighL", 0, (hip_x, -0.02, 0.0)),       # 13 world y=0.86
        ("shinL", 13, (0.0, -0.41, 0.0)),         # 14 world y=0.45
        ("footL", 14, (0.0, -0.39, 0.0)),         # 15 world y=0.06
        ("thighR", 0, (-hip_x, -0.02, 0.0)),      # 16
        ("shinR", 16, (0.0, -0.41, 0.0)),         # 17
        ("footR", 17, (0.0, -0.39, 0.0)),         # 18
    ]


def compute_world_positions(skel):
    world = [(0.0, 0.0, 0.0)] * len(skel)
    for i, (_, parent, loc) in enumerate(skel):
        if parent < 0:
            world[i] = loc
        else:
            px, py, pz = world[parent]
            world[i] = (px + loc[0], py + loc[1], pz + loc[2])
    return world


def v_add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def v_sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def v_cross(a, b):
    return (
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )


def v_norm(a):
    l = math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
    if l < 1e-8:
        return (0.0, 1.0, 0.0)
    return (a[0] / l, a[1] / l, a[2] / l)


def normalize_weights(jw_pairs: List[Tuple[int, float]]) -> Tuple[Tuple[int, int, int, int], Tuple[float, float, float, float]]:
    clean = [(int(j), max(0.0, float(w))) for j, w in jw_pairs if w > 1e-5]
    clean.sort(key=lambda x: x[1], reverse=True)
    clean = clean[:4]
    total = sum(w for _, w in clean)
    if total <= 1e-6:
        return (0, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)
    clean = [(j, w / total) for j, w in clean]
    while len(clean) < 4:
        clean.append((0, 0.0))
    return (
        (clean[0][0], clean[1][0], clean[2][0], clean[3][0]),
        (clean[0][1], clean[1][1], clean[2][1], clean[3][1]),
    )


class MeshPartBuilder:
    """Accumulates welded triangles per material with automatic smooth normals."""

    def __init__(self, material_name: str):
        self.material_name = material_name
        self.positions: List[Tuple[float, float, float]] = []
        self.uvs: List[Tuple[float, float]] = []
        self.joints: List[Tuple[int, int, int, int]] = []
        self.weights: List[Tuple[float, float, float, float]] = []
        self.tris: List[Tuple[int, int, int]] = []

    def add_vertex(self, pos, uv, joint_weights: List[Tuple[int, float]]) -> int:
        idx = len(self.positions)
        self.positions.append((float(pos[0]), float(pos[1]), float(pos[2])))
        self.uvs.append((float(uv[0]), float(uv[1])))
        j4, w4 = normalize_weights(joint_weights)
        self.joints.append(j4)
        self.weights.append(w4)
        return idx

    def add_tri(self, a: int, b: int, c: int):
        # Ensure non-degenerate
        pa, pb, pc = self.positions[a], self.positions[b], self.positions[c]
        cr = v_cross(v_sub(pb, pa), v_sub(pc, pa))
        if cr[0] * cr[0] + cr[1] * cr[1] + cr[2] * cr[2] > 1e-13:
            self.tris.append((a, b, c))

    def add_quad(self, a: int, b: int, c: int, d: int):
        self.add_tri(a, b, c)
        self.add_tri(a, c, d)

    def add_loft(self, rings: List[List[Tuple[Tuple[float, float, float], Tuple[float, float], List[Tuple[int, float]]]]], closed_u=True, cap_bottom=False, cap_top=False):
        """rings[r][s] = (pos, uv, jw). Winding assumes CCW outward when looking from outside."""
        ring_indices: List[List[int]] = []
        for ring in rings:
            idxs = [self.add_vertex(p, uv, jw) for (p, uv, jw) in ring]
            ring_indices.append(idxs)

        n_rings = len(ring_indices)
        n_seg = len(ring_indices[0])
        for r in range(n_rings - 1):
            r0 = ring_indices[r]
            r1 = ring_indices[r + 1]
            limit = n_seg if closed_u else n_seg - 1
            for s in range(limit):
                s_next = (s + 1) % n_seg
                # Outward winding (angle goes CCW around Y from +Z toward +X)
                self.add_quad(r0[s], r0[s_next], r1[s_next], r1[s])

        if cap_bottom and n_seg >= 3:
            b_ring = rings[0]
            cx = sum(v[0][0] for v in b_ring) / n_seg
            cy = sum(v[0][1] for v in b_ring) / n_seg
            cz = sum(v[0][2] for v in b_ring) / n_seg
            c_idx = self.add_vertex((cx, cy, cz), (0.5, 0.0), b_ring[0][2])
            r0 = ring_indices[0]
            for s in range(n_seg):
                self.add_tri(c_idx, r0[(s + 1) % n_seg], r0[s])

        if cap_top and n_seg >= 3:
            t_ring = rings[-1]
            cx = sum(v[0][0] for v in t_ring) / n_seg
            cy = sum(v[0][1] for v in t_ring) / n_seg
            cz = sum(v[0][2] for v in t_ring) / n_seg
            c_idx = self.add_vertex((cx, cy, cz), (0.5, 1.0), t_ring[0][2])
            rt = ring_indices[-1]
            for s in range(n_seg):
                self.add_tri(c_idx, rt[s], rt[(s + 1) % n_seg])

    def add_ellipsoid(self, center, radii, stacks, slices, jw, rot_x=0.0, rot_z=0.0):
        cx, cy, cz = center
        rx, ry, rz = radii
        crx, srx = math.cos(rot_x), math.sin(rot_x)
        crz, srz = math.cos(rot_z), math.sin(rot_z)

        def xform(x, y, z):
            # rotate X then Z
            y1 = y * crx - z * srx
            z1 = y * srx + z * crx
            x2 = x * crz - y1 * srz
            y2 = x * srz + y1 * crz
            return (cx + x2, cy + y2, cz + z1)

        verts: List[List[int]] = []
        for i in range(1, stacks):
            phi = -0.5 * math.pi + math.pi * i / stacks
            cp, sp = math.cos(phi), math.sin(phi)
            ring = []
            for j in range(slices):
                th = 2.0 * math.pi * j / slices
                px = math.sin(th) * cp * rx
                py = sp * ry
                pz = math.cos(th) * cp * rz
                ring.append(self.add_vertex(xform(px, py, pz), (j / slices, i / stacks), jw))
            verts.append(ring)

        south = self.add_vertex(xform(0.0, -ry, 0.0), (0.5, 0.0), jw)
        north = self.add_vertex(xform(0.0, ry, 0.0), (0.5, 1.0), jw)

        for j in range(slices):
            jn = (j + 1) % slices
            self.add_tri(south, verts[0][jn], verts[0][j])
        for i in range(len(verts) - 1):
            for j in range(slices):
                jn = (j + 1) % slices
                self.add_quad(verts[i][j], verts[i][jn], verts[i + 1][jn], verts[i + 1][j])
        top_r = verts[-1]
        for j in range(slices):
            jn = (j + 1) % slices
            self.add_tri(north, top_r[j], top_r[jn])

    def add_tapered_capsule_chain(self, points_radii: List[Tuple[Tuple[float, float, float], float, float, List[Tuple[int, float]]]], segs: int, cap_start=True, cap_end=True):
        """Lofts a chain of oval rings along Y/bone axis. radii = (rx, rz)."""
        rings = []
        n = len(points_radii)
        for ri, (center, rx, rz, jw) in enumerate(points_radii):
            cx, cy, cz = center
            ring = []
            for s in range(segs):
                th = 2.0 * math.pi * s / segs
                px = cx + math.sin(th) * rx
                pz = cz + math.cos(th) * rz
                ring.append(((px, cy, pz), (s / segs, ri / max(1, n - 1)), jw))
            rings.append(ring)
        self.add_loft(rings, closed_u=True, cap_bottom=cap_start, cap_top=cap_end)

    def compute_smooth_normals(self) -> List[Tuple[float, float, float]]:
        accum = [[0.0, 0.0, 0.0] for _ in range(len(self.positions))]
        for a, b, c in self.tris:
            pa, pb, pc = self.positions[a], self.positions[b], self.positions[c]
            fn = v_cross(v_sub(pb, pa), v_sub(pc, pa))
            for idx in (a, b, c):
                accum[idx][0] += fn[0]
                accum[idx][1] += fn[1]
                accum[idx][2] += fn[2]
        return [v_norm((nx, ny, nz)) for nx, ny, nz in accum]


def build_human_parts(gender: str, lod: int) -> Dict[str, MeshPartBuilder]:
    is_fem = gender == "FEMALE"
    is_lod0 = lod == 0
    skel = make_skeleton(gender)
    wpos = compute_world_positions(skel)

    parts = {
        "skin": MeshPartBuilder("skin"),
        "eye_sclera": MeshPartBuilder("eye_sclera"),
        "eye_iris": MeshPartBuilder("eye_iris"),
        "eyebrow": MeshPartBuilder("eyebrow"),
        "lips": MeshPartBuilder("lips"),
        "top_garment": MeshPartBuilder("top_garment"),
        "bottom_garment": MeshPartBuilder("bottom_garment"),
        "shoes": MeshPartBuilder("shoes"),
    }

    # --- 1. SCULPTED TORSO (top_garment) ---
    # Profile levels from hip hem (y=0.79) up to collar base (y=1.445)
    # Each entry: (y, rx, rz_front, rz_back, chest_sculpt, jw)
    if is_fem:
        torso_levels = [
            (0.79, 0.174, 0.118, 0.122, 0.000, [(0, 0.85), (1, 0.15)]),
            (0.86, 0.168, 0.114, 0.120, 0.000, [(0, 0.70), (1, 0.30)]),
            (0.95, 0.145, 0.102, 0.105, 0.000, [(0, 0.30), (1, 0.70)]),
            (1.04, 0.122, 0.092, 0.094, 0.000, [(1, 0.80), (2, 0.20)]),  # slender waist
            (1.13, 0.136, 0.104, 0.098, 0.012, [(1, 0.35), (2, 0.65)]),
            (1.22, 0.158, 0.122, 0.106, 0.030, [(2, 0.90), (1, 0.10)]),  # sculpted bust contour
            (1.31, 0.165, 0.116, 0.108, 0.016, [(2, 0.95), (3, 0.05)]),
            (1.38, 0.160, 0.096, 0.096, 0.000, [(2, 0.85), (3, 0.15)]),  # shoulder line
            (1.43, 0.100, 0.072, 0.075, 0.000, [(2, 0.60), (3, 0.40)]),  # collar slope
            (1.445, 0.062, 0.056, 0.058, 0.000, [(3, 0.75), (2, 0.25)]), # neckline opening
        ]
    else:
        torso_levels = [
            (0.79, 0.166, 0.116, 0.118, 0.000, [(0, 0.85), (1, 0.15)]),
            (0.87, 0.158, 0.112, 0.114, 0.000, [(0, 0.70), (1, 0.30)]),
            (0.96, 0.150, 0.108, 0.106, 0.000, [(0, 0.30), (1, 0.70)]),
            (1.05, 0.146, 0.108, 0.104, 0.004, [(1, 0.80), (2, 0.20)]),  # athletic waist
            (1.15, 0.166, 0.122, 0.110, 0.014, [(1, 0.35), (2, 0.65)]),
            (1.25, 0.188, 0.134, 0.116, 0.020, [(2, 0.92), (1, 0.08)]),  # chest / lats
            (1.34, 0.198, 0.124, 0.112, 0.010, [(2, 0.94), (3, 0.06)]),
            (1.40, 0.190, 0.104, 0.100, 0.000, [(2, 0.85), (3, 0.15)]),
            (1.44, 0.116, 0.078, 0.078, 0.000, [(2, 0.60), (3, 0.40)]),
            (1.455, 0.070, 0.062, 0.062, 0.000, [(3, 0.75), (2, 0.25)]),
        ]

    t_segs = 18 if is_lod0 else 10
    torso_rings = []
    for ri, (y, rx, rzf, rzb, csculpt, base_jw) in enumerate(torso_levels):
        ring = []
        for s in range(t_segs):
            th = 2.0 * math.pi * s / t_segs
            sx, cz = math.sin(th), math.cos(th)
            # Squared-superellipse blend for natural ribcage/shoulder width
            r_x = sx * rx * (1.0 + 0.05 * abs(sx) * abs(cz))
            rz = rzf if cz >= 0 else rzb
            r_z = cz * rz
            if cz > 0.15:
                # Subtle bilateral chest contour & sternum groove
                pec_lobe = math.exp(-((abs(sx) - 0.45) ** 2) / 0.14)
                r_z += csculpt * pec_lobe * cz
            elif cz < -0.25:
                # Gentle spine groove in back
                spine_dip = math.exp(-(sx * sx) / 0.06)
                r_z += 0.008 * spine_dip

            # Add slight shoulder bone weight on lateral top edges
            jw = list(base_jw)
            if y >= 1.28 and abs(sx) > 0.55:
                sh_j = 5 if sx > 0 else 9
                jw.append((sh_j, 0.30 * abs(sx)))

            ring.append(((r_x, y, r_z), (s / t_segs, ri / (len(torso_levels) - 1)), jw))
        torso_rings.append(ring)

    parts["top_garment"].add_loft(torso_rings, closed_u=True, cap_bottom=True, cap_top=False)

    # --- 2. NECK + SCULPTED HEAD (skin) ---
    neck_r = 0.050 if is_fem else 0.058
    h_segs = 20 if is_lod0 else 10
    # Neck + Head profile (y from 1.425 to 1.76)
    head_cx, head_cy, head_cz = wpos[4]  # (0, 1.52, 0)
    # Build neck as loft (1.42 .. 1.53)
    neck_levels = [
        (1.425, neck_r * 1.10, neck_r * 1.05, 0.005, [(2, 0.45), (3, 0.55)]),
        (1.465, neck_r * 0.96, neck_r * 0.96, 0.004, [(3, 0.85), (2, 0.15)]),
        (1.505, neck_r * 0.94, neck_r * 0.96, 0.002, [(3, 0.65), (4, 0.35)]),
        (1.535, neck_r * 1.02, neck_r * 1.05, 0.000, [(3, 0.25), (4, 0.75)]),
    ]
    n_segs = 14 if is_lod0 else 8
    neck_rings = []
    for ri, (y, rx, rz, zoff, jw) in enumerate(neck_levels):
        ring = []
        for s in range(n_segs):
            th = 2.0 * math.pi * s / n_segs
            ring.append(((math.sin(th) * rx, y, zoff + math.cos(th) * rz), (s / n_segs, ri / 3.0), jw))
        neck_rings.append(ring)
    parts["skin"].add_loft(neck_rings, closed_u=True, cap_bottom=True, cap_top=False)

    # Sculpted Head (lat-lon cranium + jaw/cheek/eye-socket/chin displacement)
    head_stacks = 16 if is_lod0 else 8
    head_slices = 24 if is_lod0 else 12
    head_r_x = 0.092 if is_fem else 0.098
    head_r_y = 0.118 if is_fem else 0.122
    head_r_z = 0.104 if is_fem else 0.108
    head_center_y = 1.635

    def eval_head_point(phi: float, th: float) -> Tuple[float, float, float]:
        cp, sp = math.cos(phi), math.sin(phi)
        sx, cz = math.sin(th), math.cos(th)
        # Base ellipsoid
        x = sx * cp * head_r_x
        y = sp * head_r_y
        z = cz * cp * head_r_z

        # Narrow lower jaw & taper chin smoothly
        if sp < 0.05:
            jaw_t = min(1.0, max(0.0, (0.05 - sp) / 1.05))
            taper = 1.0 - (0.34 if is_fem else 0.26) * jaw_t
            x *= taper
            # Chin forward projection around front bottom
            if cz > 0.35 and -0.78 < sp < -0.30:
                chin_bump = math.exp(-((sp + 0.56) ** 2) / 0.03) * (cz ** 2)
                z += (0.010 if is_fem else 0.014) * chin_bump
            # Jaw angle under ears
            if abs(sx) > 0.55 and cz > -0.25 and -0.45 < sp < -0.10:
                x += (0.004 if is_fem else 0.008) * (1.0 if sx > 0 else -1.0)

        # Back of cranium fullness
        if cz < 0.0 and sp > -0.2:
            z -= 0.010 * (-cz) * cp

        # Cheekbones prominence
        if cz > 0.35 and -0.22 < sp < 0.08:
            cheek_w = math.exp(-((abs(sx) - 0.52) ** 2) / 0.05) * math.exp(-((sp + 0.06) ** 2) / 0.018)
            z += 0.008 * cheek_w
            x += (0.004 if sx > 0 else -0.004) * cheek_w

        # Recessed eye sockets
        if cz > 0.55 and 0.00 < sp < 0.28:
            socket_w = math.exp(-((abs(sx) - 0.34) ** 2) / 0.022) * math.exp(-((sp - 0.13) ** 2) / 0.012)
            z -= 0.010 * socket_w

        # Brow ridge
        if cz > 0.55 and 0.22 < sp < 0.38:
            brow_w = math.exp(-((abs(sx) - 0.28) ** 2) / 0.08) * math.exp(-((sp - 0.28) ** 2) / 0.006)
            z += (0.005 if is_fem else 0.008) * brow_w

        # Sculpted nose bridge & tip
        if cz > 0.72 and abs(sx) < 0.22 and -0.18 < sp < 0.22:
            bridge = math.exp(-(sx * sx) / 0.011) * max(0.0, 1.0 - abs(sp - 0.02) / 0.22)
            tip = math.exp(-(sx * sx) / 0.013) * math.exp(-((sp + 0.07) ** 2) / 0.006)
            z += 0.012 * bridge + 0.015 * tip

        return (x, head_center_y + y, z + 0.006)

    head_jw = [(4, 0.94), (3, 0.06)]
    h_grid: List[List[int]] = []
    for i in range(1, head_stacks):
        phi = -0.5 * math.pi + math.pi * i / head_stacks
        ring = []
        for j in range(head_slices):
            th = 2.0 * math.pi * j / head_slices
            p = eval_head_point(phi, th)
            jw = [(4, 0.75), (3, 0.25)] if p[1] < 1.545 else head_jw
            ring.append(parts["skin"].add_vertex(p, (j / head_slices, i / head_stacks), jw))
        h_grid.append(ring)

    south_h = parts["skin"].add_vertex(eval_head_point(-0.5 * math.pi, 0.0), (0.5, 0.0), [(4, 0.75), (3, 0.25)])
    north_h = parts["skin"].add_vertex(eval_head_point(0.5 * math.pi, 0.0), (0.5, 1.0), head_jw)

    for j in range(head_slices):
        jn = (j + 1) % head_slices
        parts["skin"].add_tri(south_h, h_grid[0][jn], h_grid[0][j])
    for i in range(len(h_grid) - 1):
        for j in range(head_slices):
            jn = (j + 1) % head_slices
            parts["skin"].add_quad(h_grid[i][j], h_grid[i][jn], h_grid[i + 1][jn], h_grid[i + 1][j])
    for j in range(head_slices):
        jn = (j + 1) % head_slices
        parts["skin"].add_tri(north_h, h_grid[-1][j], h_grid[-1][jn])

    # Sculpted Ears (LOD0)
    if is_lod0:
        for side in (-1.0, 1.0):
            parts["skin"].add_ellipsoid(
                center=(side * (head_r_x + 0.005), head_center_y - 0.004, -0.002),
                radii=(0.011, 0.025, 0.016),
                stacks=5,
                slices=8,
                jw=[(4, 1.0)],
                rot_z=side * -0.14,
            )

    # Eyes (Sclera + Iris), Eyebrows, Lips
    eye_y = head_center_y + 0.014
    eye_x = 0.032 if is_fem else 0.034
    eye_z = 0.095 if is_fem else 0.099
    eye_st = 6 if is_lod0 else 4
    eye_sl = 8 if is_lod0 else 6
    for side in (-1.0, 1.0):
        # Sclera almond
        parts["eye_sclera"].add_ellipsoid(
            center=(side * eye_x, eye_y, eye_z),
            radii=(0.0145, 0.0095 if is_fem else 0.0088, 0.009),
            stacks=eye_st,
            slices=eye_sl,
            jw=[(4, 1.0)],
        )
        # Iris / Pupil dome slightly proud of sclera
        parts["eye_iris"].add_ellipsoid(
            center=(side * eye_x, eye_y, eye_z + 0.0065),
            radii=(0.0072, 0.0074, 0.0045),
            stacks=eye_st,
            slices=eye_sl,
            jw=[(4, 1.0)],
        )
        # Eyebrow ridge strip
        parts["eyebrow"].add_ellipsoid(
            center=(side * eye_x, eye_y + 0.018, eye_z + 0.005),
            radii=(0.017, 0.0036 if is_fem else 0.0045, 0.0045),
            stacks=4,
            slices=8 if is_lod0 else 6,
            jw=[(4, 1.0)],
            rot_z=side * 0.10,
        )

    # Sculpted Upper & Lower Lips
    parts["lips"].add_ellipsoid(
        center=(0.0, head_center_y - 0.047, eye_z - 0.002),
        radii=(0.020 if is_fem else 0.021, 0.0045, 0.0065),
        stacks=4,
        slices=10 if is_lod0 else 6,
        jw=[(4, 1.0)],
    )
    parts["lips"].add_ellipsoid(
        center=(0.0, head_center_y - 0.053, eye_z - 0.003),
        radii=(0.017 if is_fem else 0.018, 0.0045, 0.0060),
        stacks=4,
        slices=10 if is_lod0 else 6,
        jw=[(4, 1.0)],
    )

    # --- 3. ARMS & ANATOMICAL HANDS ---
    a_segs = 12 if is_lod0 else 7
    sh_y = wpos[6][1]  # 1.375
    el_y = wpos[7][1]  # 1.12
    wr_y = wpos[8][1]  # 0.885

    for is_left in (True, False):
        side = 1.0 if is_left else -1.0
        j_chest = 2
        j_sh = 5 if is_left else 9
        j_ua = 6 if is_left else 10
        j_fa = 7 if is_left else 11
        j_ha = 8 if is_left else 12

        arm_x = wpos[j_ua][0]
        r_deltoid = 0.052 if is_fem else 0.062
        r_bicep = 0.043 if is_fem else 0.052
        r_elbow = 0.036 if is_fem else 0.042
        r_fore = 0.038 if is_fem else 0.044
        r_wrist = 0.026 if is_fem else 0.030

        # Sleeve (top_garment) from shoulder cap to mid-upper-arm
        sleeve_pts = [
            ((arm_x - side * 0.035, sh_y + 0.008, 0.0), r_deltoid * 1.05, r_deltoid * 1.05, [(j_chest, 0.45), (j_sh, 0.35), (j_ua, 0.20)]),
            ((arm_x, sh_y, 0.0), r_deltoid * 1.08, r_deltoid * 1.06, [(j_sh, 0.35), (j_ua, 0.65)]),
            ((arm_x + side * 0.008, sh_y - 0.09, 0.0), r_bicep * 1.12, r_bicep * 1.10, [(j_ua, 1.0)]),
            ((arm_x + side * 0.010, sh_y - 0.16, 0.0), r_bicep * 1.08, r_bicep * 1.08, [(j_ua, 0.92), (j_fa, 0.08)]),
        ]
        parts["top_garment"].add_tapered_capsule_chain(sleeve_pts, a_segs, cap_start=True, cap_end=True)

        # Bare arm (skin) from inside sleeve through elbow to wrist
        bare_arm_pts = [
            ((arm_x + side * 0.008, sh_y - 0.13, 0.0), r_bicep * 0.95, r_bicep * 0.95, [(j_ua, 1.0)]),
            ((arm_x + side * 0.011, el_y + 0.05, 0.0), r_elbow * 1.04, r_elbow * 1.02, [(j_ua, 0.72), (j_fa, 0.28)]),
            ((arm_x + side * 0.012, el_y, 0.0), r_elbow, r_elbow, [(j_ua, 0.45), (j_fa, 0.55)]),
            ((arm_x + side * 0.012, el_y - 0.07, 0.004), r_fore, r_fore * 0.95, [(j_fa, 0.95), (j_ua, 0.05)]),
            ((arm_x + side * 0.010, wr_y + 0.04, 0.006), r_wrist * 1.10, r_wrist * 0.95, [(j_fa, 0.85), (j_ha, 0.15)]),
            ((arm_x + side * 0.010, wr_y, 0.006), r_wrist, r_wrist * 0.82, [(j_fa, 0.35), (j_ha, 0.65)]),
        ]
        parts["skin"].add_tapered_capsule_chain(bare_arm_pts, a_segs, cap_start=True, cap_end=True)

        # Sculpted Hand (attached to handL / handR)
        hx = arm_x + side * 0.010
        hy = wr_y - 0.040
        hz = 0.008
        hand_jw = [(j_ha, 0.94), (j_fa, 0.06)]
        # Palm block sculpted smoothly as flattened ellipsoid
        parts["skin"].add_ellipsoid(
            center=(hx, hy, hz),
            radii=(0.016, 0.042, 0.032),
            stacks=6 if is_lod0 else 4,
            slices=8 if is_lod0 else 6,
            jw=hand_jw,
        )

        # Opposable thumb angled forward/down
        thumb_base = (hx - side * 0.010, hy + 0.012, hz + 0.028)
        thumb_pts = [
            (thumb_base, 0.0095, 0.0095, hand_jw),
            ((thumb_base[0] - side * 0.005, thumb_base[1] - 0.022, thumb_base[2] + 0.015), 0.0082, 0.0082, [(j_ha, 1.0)]),
            ((thumb_base[0] - side * 0.006, thumb_base[1] - 0.040, thumb_base[2] + 0.022), 0.0065, 0.0065, [(j_ha, 1.0)]),
        ]
        parts["skin"].add_tapered_capsule_chain(thumb_pts, 6, cap_start=True, cap_end=True)

        if is_lod0:
            # 4 individual sculpted fingers (Index, Middle, Ring, Pinky)
            finger_specs = [
                (0.020, 0.066, 0.0074),   # index
                (0.007, 0.072, 0.0076),   # middle
                (-0.007, 0.066, 0.0072),  # ring
                (-0.020, 0.052, 0.0062),  # pinky
            ]
            for fz_off, flen, frad in finger_specs:
                f_base_y = hy - 0.032
                f_z = hz + fz_off
                f_pts = [
                    ((hx, f_base_y, f_z), frad, frad, [(j_ha, 1.0)]),
                    ((hx - side * 0.003, f_base_y - flen * 0.55, f_z), frad * 0.90, frad * 0.90, [(j_ha, 1.0)]),
                    ((hx - side * 0.007, f_base_y - flen, f_z), frad * 0.70, frad * 0.70, [(j_ha, 1.0)]),
                ]
                parts["skin"].add_tapered_capsule_chain(f_pts, 6, cap_start=True, cap_end=True)
        else:
            # LOD1 clean finger mitten tip
            parts["skin"].add_ellipsoid(
                center=(hx - side * 0.003, hy - 0.055, hz),
                radii=(0.012, 0.032, 0.027),
                stacks=4,
                slices=6,
                jw=[(j_ha, 1.0)],
            )

    # --- 4. PELVIS & LEGS (bottom_garment) + SHOES (shoes) ---
    l_segs = 12 if is_lod0 else 8
    # Pelvis bridge connecting torso & thighs cleanly
    pelvis_pts = [
        ((0.0, 0.76, 0.0), 0.145 if is_fem else 0.140, 0.098, [(0, 1.0)]),
        ((0.0, 0.82, 0.0), 0.168 if is_fem else 0.160, 0.114, [(0, 0.95), (1, 0.05)]),
        ((0.0, 0.88, 0.0), 0.164 if is_fem else 0.156, 0.112, [(0, 0.80), (1, 0.20)]),
    ]
    parts["bottom_garment"].add_tapered_capsule_chain(pelvis_pts, l_segs, cap_start=True, cap_end=True)

    for is_left in (True, False):
        j_hip = 0
        j_th = 13 if is_left else 16
        j_sh = 14 if is_left else 17
        j_ft = 15 if is_left else 18
        lx = wpos[j_th][0]
        hip_y = wpos[j_th][1]   # 0.86
        knee_y = wpos[j_sh][1]  # 0.45
        ank_y = wpos[j_ft][1]   # 0.06

        th_r = 0.084 if is_fem else 0.082
        mid_th_r = 0.074 if is_fem else 0.075
        knee_r = 0.056 if is_fem else 0.058
        calf_r = 0.059 if is_fem else 0.062
        cuff_r = 0.048

        leg_pts = [
            ((lx, hip_y + 0.02, 0.0), th_r, th_r * 1.04, [(j_hip, 0.40), (j_th, 0.60)]),
            ((lx, hip_y - 0.14, 0.004), mid_th_r, mid_th_r * 1.05, [(j_th, 0.96), (j_hip, 0.04)]),
            ((lx, knee_y + 0.07, 0.006), knee_r * 1.06, knee_r * 1.04, [(j_th, 0.78), (j_sh, 0.22)]),
            ((lx, knee_y, 0.006), knee_r, knee_r, [(j_th, 0.45), (j_sh, 0.55)]),
            ((lx, knee_y - 0.11, -0.006), calf_r, calf_r * 1.05, [(j_sh, 0.95), (j_th, 0.05)]),
            ((lx, ank_y + 0.10, -0.002), cuff_r * 1.06, cuff_r * 1.04, [(j_sh, 0.92), (j_ft, 0.08)]),
            ((lx, ank_y + 0.02, 0.0), cuff_r, cuff_r, [(j_sh, 0.60), (j_ft, 0.40)]),
        ]
        parts["bottom_garment"].add_tapered_capsule_chain(leg_pts, l_segs, cap_start=True, cap_end=True)

        # Sculpted Sneaker / Shoe (rests flat at y = 0.000, toe extends toward +Z)
        sh_segs = 12 if is_lod0 else 8
        shoe_jw = [(j_ft, 0.94), (j_sh, 0.06)]
        # Build shoe as vertical profile rings shifted forward toward +Z
        shoe_levels = [
            (0.000, 0.022, 0.048, 0.108, shoe_jw),  # flat outsole
            (0.018, 0.025, 0.051, 0.112, shoe_jw),  # midsole lip
            (0.042, 0.020, 0.047, 0.098, shoe_jw),  # vamp / toe box
            (0.066, 0.004, 0.042, 0.062, [(j_ft, 0.80), (j_sh, 0.20)]),  # tongue
            (0.086, -0.006, 0.042, 0.050, [(j_ft, 0.65), (j_sh, 0.35)]), # collar cuff
        ]
        s_rings = []
        for ri, (sy, z_center, srx, srz, sjw) in enumerate(shoe_levels):
            ring = []
            for s in range(sh_segs):
                th = 2.0 * math.pi * s / sh_segs
                px = lx + math.sin(th) * srx
                pz = z_center + math.cos(th) * srz
                ring.append(((px, sy, pz), (s / sh_segs, ri / (len(shoe_levels) - 1)), sjw))
            s_rings.append(ring)
        parts["shoes"].add_loft(s_rings, closed_u=True, cap_bottom=True, cap_top=True)

    return parts


def build_hair_part(style_idx: int) -> Dict[str, MeshPartBuilder]:
    """Builds modular sculpted hairstyle anchored to head (joint 4) / neck (3) / chest (2)."""
    hair = MeshPartBuilder("hair")
    head_cy = 1.635
    head_jw = [(4, 1.0)]

    def add_hair_cap(rx=0.103, ry=0.123, rz=0.112, cy_off=0.010, cz_off=0.002, min_phi=-0.12, stacks=10, slices=18, asym_x=0.0):
        grid = []
        for i in range(stacks + 1):
            phi = min_phi + (0.5 * math.pi - min_phi) * (i / stacks)
            cp, sp = math.cos(phi), math.sin(phi)
            ring = []
            for j in range(slices):
                th = 2.0 * math.pi * j / slices
                sx, cz = math.sin(th), math.cos(th)
                # Natural forehead hairline curve: higher at center front, dips at temples, covers nape in back
                r_scale = 1.0
                if cz > 0.45 and i <= 2:
                    # Slight widow's peak / forehead frame
                    phi_nudge = 0.05 * math.cos(sx * 3.0)
                    y = math.sin(phi + phi_nudge) * ry
                else:
                    y = sp * ry
                # Nape extension in back
                if cz < -0.25 and i <= 2:
                    y -= 0.032 * (-cz)
                x = sx * cp * rx + asym_x * (sp + 0.5)
                z = cz * cp * rz + cz_off
                ring.append(hair.add_vertex((x, head_cy + cy_off + y, z), (j / slices, i / stacks), head_jw))
            grid.append(ring)

        north = hair.add_vertex((asym_x, head_cy + cy_off + ry, cz_off), (0.5, 1.0), head_jw)
        for i in range(len(grid) - 1):
            for j in range(slices):
                jn = (j + 1) % slices
                hair.add_quad(grid[i][j], grid[i][jn], grid[i + 1][jn], grid[i + 1][j])
        for j in range(slices):
            jn = (j + 1) % slices
            hair.add_tri(north, grid[-1][j], grid[-1][jn])

    if style_idx == 0:
        # 0: Classic Crop — sculpted short cap + subtle front quiff + temple sideburns
        add_hair_cap(rx=0.103, ry=0.122, rz=0.111, cy_off=0.012, min_phi=-0.05)
        hair.add_ellipsoid((0.0, head_cy + 0.115, 0.055), (0.068, 0.028, 0.048), 6, 12, head_jw, rot_x=-0.22)
        for s in (-1.0, 1.0):
            hair.add_ellipsoid((s * 0.092, head_cy + 0.012, 0.018), (0.013, 0.030, 0.024), 4, 8, head_jw)

    elif style_idx == 1:
        # 1: Urban Spikes — textured cap + dynamic swept-up hair spikes
        add_hair_cap(rx=0.102, ry=0.120, rz=0.110, cy_off=0.010, min_phi=-0.02)
        spike_specs = [
            ((0.0, head_cy + 0.150, 0.048), (0.024, 0.048, 0.028), -0.35, 0.0),
            ((-0.036, head_cy + 0.145, 0.038), (0.022, 0.044, 0.026), -0.25, 0.25),
            ((0.036, head_cy + 0.145, 0.038), (0.022, 0.044, 0.026), -0.25, -0.25),
            ((0.0, head_cy + 0.156, -0.002), (0.028, 0.050, 0.032), -0.10, 0.0),
            ((-0.040, head_cy + 0.135, -0.018), (0.024, 0.040, 0.028), 0.10, 0.30),
            ((0.040, head_cy + 0.135, -0.018), (0.024, 0.040, 0.028), 0.10, -0.30),
        ]
        for ctr, rad, rx_a, rz_a in spike_specs:
            hair.add_ellipsoid(ctr, rad, 5, 8, head_jw, rot_x=rx_a, rot_z=rz_a)

    elif style_idx == 2:
        # 2: Side Part — asymmetric swept bangs + side volume
        add_hair_cap(rx=0.106, ry=0.124, rz=0.114, cy_off=0.014, min_phi=-0.06, asym_x=0.008)
        hair.add_ellipsoid((0.026, head_cy + 0.102, 0.072), (0.066, 0.030, 0.042), 6, 12, head_jw, rot_x=-0.30, rot_z=-0.22)
        hair.add_ellipsoid((-0.058, head_cy + 0.095, 0.040), (0.044, 0.028, 0.056), 5, 10, head_jw, rot_z=0.25)

    elif style_idx == 3:
        # 3: Long Flowing / Braid — temple framing + cascading back locks down to upper chest
        add_hair_cap(rx=0.106, ry=0.125, rz=0.115, cy_off=0.014, min_phi=-0.10)
        for s in (-1.0, 1.0):
            # Side framing locks
            strand = [
                ((s * 0.088, head_cy + 0.040, 0.042), 0.024, 0.024, [(4, 0.90), (3, 0.10)]),
                ((s * 0.094, head_cy - 0.045, 0.028), 0.022, 0.022, [(4, 0.60), (3, 0.40)]),
                ((s * 0.098, head_cy - 0.130, 0.016), 0.018, 0.018, [(4, 0.25), (3, 0.55), (2, 0.20)]),
                ((s * 0.095, head_cy - 0.205, 0.010), 0.012, 0.012, [(2, 0.70), (3, 0.30)]),
            ]
            hair.add_tapered_capsule_chain(strand, 8, cap_start=True, cap_end=True)

        # Full back cascading mane / braid
        back_mane = [
            ((0.0, head_cy + 0.020, -0.078), 0.088, 0.042, [(4, 0.92), (3, 0.08)]),
            ((0.0, head_cy - 0.075, -0.094), 0.082, 0.040, [(4, 0.50), (3, 0.50)]),
            ((0.0, head_cy - 0.175, -0.104), 0.072, 0.036, [(3, 0.45), (2, 0.55)]),
            ((0.0, head_cy - 0.275, -0.112), 0.056, 0.030, [(2, 0.85), (3, 0.15)]),
            ((0.0, head_cy - 0.355, -0.115), 0.032, 0.022, [(2, 0.95), (3, 0.05)]),
        ]
        hair.add_tapered_capsule_chain(back_mane, 12, cap_start=True, cap_end=True)

    elif style_idx == 4:
        # 4: Festive Bun — pulled-back sleek cap + high sculpted bun at crown-back
        add_hair_cap(rx=0.102, ry=0.120, rz=0.110, cy_off=0.010, min_phi=-0.06)
        hair.add_ellipsoid((0.0, head_cy + 0.120, -0.086), (0.058, 0.055, 0.055), 8, 14, head_jw)
        hair.add_ellipsoid((0.0, head_cy + 0.096, -0.068), (0.034, 0.022, 0.026), 5, 10, head_jw)

    else:
        # 5: Royal Turban (Pagdi) — layered diagonal cloth wraps + kalgi fold + tail drape
        add_hair_cap(rx=0.102, ry=0.118, rz=0.108, cy_off=0.008, min_phi=0.02)
        wraps = [
            ((0.0, head_cy + 0.082, 0.002), (0.126, 0.044, 0.134), 0.08, 0.10),
            ((0.0, head_cy + 0.110, 0.000), (0.122, 0.042, 0.128), -0.06, -0.12),
            ((0.0, head_cy + 0.136, -0.004), (0.106, 0.038, 0.114), 0.04, 0.06),
            ((0.0, head_cy + 0.145, 0.088), (0.022, 0.044, 0.020), -0.25, 0.0),  # front crest pleat
        ]
        for ctr, rad, rx_a, rz_a in wraps:
            hair.add_ellipsoid(ctr, rad, 8, 16, head_jw, rot_x=rx_a, rot_z=rz_a)
        # Back drape tail
        drape = [
            ((0.032, head_cy + 0.065, -0.108), 0.030, 0.016, [(4, 0.90), (3, 0.10)]),
            ((0.036, head_cy - 0.045, -0.120), 0.026, 0.014, [(4, 0.45), (3, 0.55)]),
            ((0.038, head_cy - 0.145, -0.125), 0.020, 0.010, [(2, 0.65), (3, 0.35)]),
        ]
        hair.add_tapered_capsule_chain(drape, 8, cap_start=True, cap_end=True)

    return {"hair": hair}


def quat_from_euler_xyz(rx: float, ry: float, rz: float) -> Tuple[float, float, float, float]:
    cx, sx = math.cos(rx * 0.5), math.sin(rx * 0.5)
    cy, sy = math.cos(ry * 0.5), math.sin(ry * 0.5)
    cz, sz = math.cos(rz * 0.5), math.sin(rz * 0.5)
    w = cx * cy * cz + sx * sy * sz
    x = sx * cy * cz - cx * sy * sz
    y = cx * sy * cz + sx * cy * sz
    z = cx * cy * sz - sx * sy * cz
    l = math.sqrt(x * x + y * y + z * z + w * w) or 1.0
    return (x / l, y / l, z / l, w / l)


def build_glb_bytes(skel, parts: Dict[str, MeshPartBuilder], material_colors: Dict[str, List[float]], include_animations: bool = True) -> bytes:
    bin_buf = bytearray()
    buffer_views = []
    accessors = []

    def append_bin(raw: bytes, target=None) -> Tuple[int, int]:
        while len(bin_buf) % 4 != 0:
            bin_buf.append(0)
        offset = len(bin_buf)
        bin_buf.extend(raw)
        bv_idx = len(buffer_views)
        bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(raw)}
        if target is not None:
            bv["target"] = target
        buffer_views.append(bv)
        return bv_idx, len(raw)

    def add_vec3_accessor(data: List[Tuple[float, float, float]], target=34962) -> int:
        raw = bytearray()
        mn = [1e9, 1e9, 1e9]
        mx = [-1e9, -1e9, -1e9]
        for x, y, z in data:
            raw.extend(struct.pack("<fff", x, y, z))
            if x < mn[0]: mn[0] = x
            if y < mn[1]: mn[1] = y
            if z < mn[2]: mn[2] = z
            if x > mx[0]: mx[0] = x
            if y > mx[1]: mx[1] = y
            if z > mx[2]: mx[2] = z
        bv, _ = append_bin(bytes(raw), target)
        acc_idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(data),
            "type": "VEC3",
            "min": mn,
            "max": mx,
        })
        return acc_idx

    def add_vec2_accessor(data: List[Tuple[float, float]]) -> int:
        raw = bytearray()
        for u, v in data:
            raw.extend(struct.pack("<ff", u, v))
        bv, _ = append_bin(bytes(raw), 34962)
        acc_idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(data),
            "type": "VEC2",
        })
        return acc_idx

    def add_ubyte4_accessor(data: List[Tuple[int, int, int, int]]) -> int:
        raw = bytearray()
        for a, b, c, d in data:
            raw.extend(struct.pack("<BBBB", a & 0xFF, b & 0xFF, c & 0xFF, d & 0xFF))
        bv, _ = append_bin(bytes(raw), 34962)
        acc_idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5121,
            "count": len(data),
            "type": "VEC4",
        })
        return acc_idx

    def add_vec4_accessor(data: List[Tuple[float, float, float, float]], target=None) -> int:
        raw = bytearray()
        for a, b, c, d in data:
            raw.extend(struct.pack("<ffff", a, b, c, d))
        bv, _ = append_bin(bytes(raw), target)
        acc_idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(data),
            "type": "VEC4",
        })
        return acc_idx

    def add_scalar_float_accessor(data: List[float]) -> int:
        raw = bytearray()
        for v in data:
            raw.extend(struct.pack("<f", v))
        bv, _ = append_bin(bytes(raw), None)
        acc_idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(data),
            "type": "SCALAR",
            "min": [min(data)] if data else [0.0],
            "max": [max(data)] if data else [0.0],
        })
        return acc_idx

    def add_indices_accessor(tris: List[Tuple[int, int, int]]) -> int:
        raw = bytearray()
        flat_count = len(tris) * 3
        for a, b, c in tris:
            raw.extend(struct.pack("<HHH", a, b, c))
        bv, _ = append_bin(bytes(raw), 34963)
        acc_idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5123,
            "count": flat_count,
            "type": "SCALAR",
        })
        return acc_idx

    # Build materials & primitives
    materials = []
    primitives = []
    for mat_name, builder in parts.items():
        if not builder.tris:
            continue
        mat_idx = len(materials)
        rgba = material_colors.get(mat_name, [0.85, 0.85, 0.85, 1.0])
        materials.append({
            "name": mat_name,
            "pbrMetallicRoughness": {
                "baseColorFactor": rgba,
                "metallicFactor": 0.04,
                "roughnessFactor": 0.72,
            },
        })
        normals = builder.compute_smooth_normals()
        pos_acc = add_vec3_accessor(builder.positions)
        nrm_acc = add_vec3_accessor(normals)
        uv_acc = add_vec2_accessor(builder.uvs)
        jnt_acc = add_ubyte4_accessor(builder.joints)
        wgt_acc = add_vec4_accessor(builder.weights, target=34962)
        idx_acc = add_indices_accessor(builder.tris)
        primitives.append({
            "attributes": {
                "POSITION": pos_acc,
                "NORMAL": nrm_acc,
                "TEXCOORD_0": uv_acc,
                "JOINTS_0": jnt_acc,
                "WEIGHTS_0": wgt_acc,
            },
            "indices": idx_acc,
            "material": mat_idx,
        })

    # Build nodes: 0..18 = joints, 19 = MeshRoot
    children_map: Dict[int, List[int]] = {i: [] for i in range(len(skel))}
    for i, (_, parent, _) in enumerate(skel):
        if parent >= 0:
            children_map[parent].append(i)

    nodes = []
    for i, (name, _, loc) in enumerate(skel):
        node_obj = {
            "name": name,
            "translation": [round(loc[0], 5), round(loc[1], 5), round(loc[2], 5)],
            "rotation": [0.0, 0.0, 0.0, 1.0],
            "scale": [1.0, 1.0, 1.0],
        }
        if children_map[i]:
            node_obj["children"] = children_map[i]
        nodes.append(node_obj)

    mesh_node_idx = len(nodes)
    nodes.append({
        "name": "AvatarMesh",
        "mesh": 0,
        "skin": 0,
    })

    # Inverse bind matrices (column-major 4x4 translation by -world_pos)
    wpos = compute_world_positions(skel)
    ibm_raw = bytearray()
    for wx, wy, wz in wpos:
        mat = [
            1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            -wx, -wy, -wz, 1.0,
        ]
        ibm_raw.extend(struct.pack("<16f", *mat))
    ibm_bv, _ = append_bin(bytes(ibm_raw), None)
    ibm_acc = len(accessors)
    accessors.append({
        "bufferView": ibm_bv,
        "componentType": 5126,
        "count": len(skel),
        "type": "MAT4",
    })

    animations = []
    if include_animations:
        # Embedded Idle & Walk reference clips
        t_idle = [0.0, 1.0, 2.0]
        t_idle_acc = add_scalar_float_accessor(t_idle)
        q_chest_0 = quat_from_euler_xyz(0.0, 0.0, 0.0)
        q_chest_1 = quat_from_euler_xyz(0.025, 0.0, 0.0)
        q_armL_0 = quat_from_euler_xyz(0.0, 0.0, -0.07)
        q_armL_1 = quat_from_euler_xyz(0.04, 0.0, -0.09)
        q_armR_0 = quat_from_euler_xyz(0.0, 0.0, 0.07)
        q_armR_1 = quat_from_euler_xyz(-0.04, 0.0, 0.09)
        animations.append({
            "name": "Idle",
            "samplers": [
                {"input": t_idle_acc, "interpolation": "LINEAR", "output": add_vec4_accessor([q_chest_0, q_chest_1, q_chest_0])},
                {"input": t_idle_acc, "interpolation": "LINEAR", "output": add_vec4_accessor([q_armL_0, q_armL_1, q_armL_0])},
                {"input": t_idle_acc, "interpolation": "LINEAR", "output": add_vec4_accessor([q_armR_0, q_armR_1, q_armR_0])},
            ],
            "channels": [
                {"sampler": 0, "target": {"node": 2, "path": "rotation"}},
                {"sampler": 1, "target": {"node": 6, "path": "rotation"}},
                {"sampler": 2, "target": {"node": 10, "path": "rotation"}},
            ],
        })

        t_walk = [0.0, 0.25, 0.50, 0.75, 1.0]
        t_walk_acc = add_scalar_float_accessor(t_walk)
        th_L = [quat_from_euler_xyz(a, 0.0, 0.0) for a in (0.0, -0.46, 0.0, 0.42, 0.0)]
        th_R = [quat_from_euler_xyz(a, 0.0, 0.0) for a in (0.0, 0.42, 0.0, -0.46, 0.0)]
        sh_L = [quat_from_euler_xyz(a, 0.0, 0.0) for a in (0.06, 0.12, 0.06, 0.52, 0.06)]
        sh_R = [quat_from_euler_xyz(a, 0.0, 0.0) for a in (0.06, 0.52, 0.06, 0.12, 0.06)]
        ar_L = [quat_from_euler_xyz(a, 0.0, -0.07) for a in (0.0, 0.34, 0.0, -0.32, 0.0)]
        ar_R = [quat_from_euler_xyz(a, 0.0, 0.07) for a in (0.0, -0.32, 0.0, 0.34, 0.0)]
        animations.append({
            "name": "Walk",
            "samplers": [
                {"input": t_walk_acc, "interpolation": "LINEAR", "output": add_vec4_accessor(th_L)},
                {"input": t_walk_acc, "interpolation": "LINEAR", "output": add_vec4_accessor(th_R)},
                {"input": t_walk_acc, "interpolation": "LINEAR", "output": add_vec4_accessor(sh_L)},
                {"input": t_walk_acc, "interpolation": "LINEAR", "output": add_vec4_accessor(sh_R)},
                {"input": t_walk_acc, "interpolation": "LINEAR", "output": add_vec4_accessor(ar_L)},
                {"input": t_walk_acc, "interpolation": "LINEAR", "output": add_vec4_accessor(ar_R)},
            ],
            "channels": [
                {"sampler": 0, "target": {"node": 13, "path": "rotation"}},
                {"sampler": 1, "target": {"node": 16, "path": "rotation"}},
                {"sampler": 2, "target": {"node": 14, "path": "rotation"}},
                {"sampler": 3, "target": {"node": 17, "path": "rotation"}},
                {"sampler": 4, "target": {"node": 6, "path": "rotation"}},
                {"sampler": 5, "target": {"node": 10, "path": "rotation"}},
            ],
        })

    gltf = {
        "asset": {"version": "2.0", "generator": "HMWorld-Humanoid-Rig-Generator"},
        "scene": 0,
        "scenes": [{"nodes": [0, mesh_node_idx]}],
        "nodes": nodes,
        "meshes": [{"name": "HumanoidMesh", "primitives": primitives}],
        "materials": materials,
        "skins": [{"joints": list(range(len(skel))), "inverseBindMatrices": ibm_acc, "skeleton": 0}],
        "animations": animations,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_buf)}],
    }

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    while len(json_bytes) % 4 != 0:
        json_bytes += b" "
    while len(bin_buf) % 4 != 0:
        bin_buf.append(0)

    total_len = 12 + 8 + len(json_bytes) + 8 + len(bin_buf)
    header = struct.pack("<III", 0x46546C67, 2, total_len)
    j_chunk = struct.pack("<II", len(json_bytes), 0x4E4F534A) + json_bytes
    b_chunk = struct.pack("<II", len(bin_buf), 0x004E4942) + bytes(bin_buf)
    return header + j_chunk + b_chunk


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    default_colors = {
        "skin": [0.78, 0.55, 0.36, 1.0],
        "eye_sclera": [0.97, 0.98, 0.99, 1.0],
        "eye_iris": [0.18, 0.12, 0.08, 1.0],
        "eyebrow": [0.12, 0.10, 0.09, 1.0],
        "lips": [0.68, 0.34, 0.33, 1.0],
        "top_garment": [0.95, 0.56, 0.12, 1.0],
        "bottom_garment": [0.13, 0.17, 0.24, 1.0],
        "shoes": [0.95, 0.96, 0.98, 1.0],
        "hair": [0.12, 0.09, 0.08, 1.0],
    }

    specs = [
        ("hm_human_male_lod0.glb", "MALE", 0),
        ("hm_human_male_lod1.glb", "MALE", 1),
        ("hm_human_female_lod0.glb", "FEMALE", 0),
        ("hm_human_female_lod1.glb", "FEMALE", 1),
    ]
    for fname, gender, lod in specs:
        skel = make_skeleton(gender)
        parts = build_human_parts(gender, lod)
        tris = sum(len(b.tris) for b in parts.values())
        verts = sum(len(b.positions) for b in parts.values())
        glb = build_glb_bytes(skel, parts, default_colors, include_animations=True)
        out_path = os.path.join(OUT_DIR, fname)
        with open(out_path, "wb") as f:
            f.write(glb)
        print(f"Wrote {fname}: {tris} tris, {verts} verts, {len(glb)} bytes")

    # Modular hair GLBs use Male/Neutral skeleton (shared joint indices 0..18)
    hair_skel = make_skeleton("MALE")
    for style_idx in range(6):
        parts = build_hair_part(style_idx)
        tris = sum(len(b.tris) for b in parts.values())
        verts = sum(len(b.positions) for b in parts.values())
        glb = build_glb_bytes(hair_skel, parts, default_colors, include_animations=False)
        fname = f"hm_hair_{style_idx}.glb"
        out_path = os.path.join(OUT_DIR, fname)
        with open(out_path, "wb") as f:
            f.write(glb)
        print(f"Wrote {fname}: {tris} tris, {verts} verts, {len(glb)} bytes")


if __name__ == "__main__":
    main()
