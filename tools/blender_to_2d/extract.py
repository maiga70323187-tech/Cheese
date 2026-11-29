"""Convertit les rigs Blender (stickmen) en données 2D (vue de face) : os + pièces colorées par os."""
import sys, struct, json
from pathlib import Path
from blender_asset_tracer import blendfile
from shapely.geometry import Polygon, MultiPolygon
from shapely.ops import unary_union

def foff(block, name):
    for f in block.dna_type.fields:
        if f.name.name_only == name:
            return f.offset
    raise KeyError(name)

def obmat(ob):
    raw = ob.raw_data(); o = foff(ob, b'obmat')
    m = struct.unpack_from('<16f', raw, o)
    return [[m[c * 4 + r] for c in range(4)] for r in range(4)]   # m[ligne][colonne]

def apply(M, v):
    return [sum(M[r][c] * (v[c] if c < 3 else 1.0) for c in range(4)) for r in range(3)]

def to2d(v):  # vue de face : x à droite, y vers le bas
    return (v[0], -v[2])

def bones_of(bf, ob):
    M = obmat(ob)
    ar = ob.get_pointer(b'data')
    out = []
    def walk(b, parent):
        while b:
            nm = b.get(b'name'); nm = nm.decode() if isinstance(nm, bytes) else nm
            h = apply(M, b.get(b'arm_head')); t = apply(M, b.get(b'arm_tail'))
            out.append({'name': nm, 'parent': parent, 'head': to2d(h), 'tail': to2d(t)})
            ch = b.get_pointer((b'childbase', b'first'))
            if ch: walk(ch, nm)
            b = b.get_pointer(b'next')
    walk(ar.get_pointer((b'bonebase', b'first')), None)
    return out

def mesh_parts(bf, ob, default_bone):
    M = obmat(ob)
    me = ob.get_pointer(b'data')
    nv = me.get(b'totvert'); npoly = me.get(b'totpoly')
    mv = me.get_pointer(b'mvert'); raw = mv.raw_data(); st = len(raw) // nv
    verts = [apply(M, struct.unpack_from('<3f', raw, i * st)) for i in range(nv)]
    mp = me.get_pointer(b'mpoly'); praw = mp.raw_data(); pst = len(praw) // npoly
    o_ls = foff(mp, b'loopstart'); o_tl = foff(mp, b'totloop'); o_mat = foff(mp, b'mat_nr')
    ml = me.get_pointer(b'mloop'); lraw = ml.raw_data(); lst = 8
    o_v = foff(ml, b'v')
    # groupes de sommets → noms d'os
    names = []
    g = me.get_pointer((b'vertex_group_names', b'first')) if me.has_field(b'vertex_group_names') else None
    if g is None: g = ob.get_pointer((b'defbase', b'first'))
    while g:
        n = g.get(b'name'); names.append(n.decode() if isinstance(n, bytes) else n); g = g.get_pointer(b'next')
    # poids
    dom = [default_bone] * nv
    dv = me.get_pointer(b'dvert')
    if dv is not None and names:
        draw = dv.raw_data(); dst = len(draw) // nv
        o_dw = foff(dv, b'dw'); o_tw = foff(dv, b'totweight')
        for i in range(nv):
            addr = struct.unpack_from('<Q', draw, i * dst + o_dw)[0]
            tw = struct.unpack_from('<i', draw, i * dst + o_tw)[0]
            if addr == 0 or tw == 0: continue
            blk = bf.dereference_pointer(addr)
            br = blk.raw_data()
            best = None; bw = -1
            for k in range(tw):
                gi, w = struct.unpack_from('<if', br, k * 8)
                if w > bw and 0 <= gi < len(names): bw = w; best = names[gi]
            if best: dom[i] = best
    mats = []
    try:
        for p in me.iter_array_of_pointers(b'mat', me.get(b'totcol')):
            mats.append([p.get(b'r'), p.get(b'g'), p.get(b'b')] if p else [0, 0, 0])
    except Exception:
        pass
    groups = {}
    for pi in range(npoly):
        ls = struct.unpack_from('<i', praw, pi * pst + o_ls)[0]
        tl = struct.unpack_from('<i', praw, pi * pst + o_tl)[0]
        mat = struct.unpack_from('<h', praw, pi * pst + o_mat)[0]
        idx = [struct.unpack_from('<I', lraw, (ls + k) * lst + o_v)[0] for k in range(tl)]
        votes = {}
        for i in idx: votes[dom[i]] = votes.get(dom[i], 0) + 1
        bone = max(votes, key=votes.get)
        pts = [to2d(verts[i]) for i in idx]
        poly = Polygon(pts)
        if not poly.is_valid: poly = poly.buffer(0)
        if poly.area < 1e-9: continue
        ys = sum(verts[i][1] for i in idx) / tl
        groups.setdefault((bone, mat), []).append((poly, ys))
    parts = []
    for (bone, mat), lst in groups.items():
        u = unary_union([p for p, _ in lst]).buffer(0.004).buffer(-0.002)
        depth = sum(y for _, y in lst) / len(lst)
        geoms = list(u.geoms) if isinstance(u, MultiPolygon) else [u]
        for gpoly in geoms:
            if gpoly.area < 1e-5: continue
            s = gpoly.simplify(0.004, preserve_topology=True)
            parts.append({
                'bone': bone, 'color': mats[mat] if mat < len(mats) else [0, 0, 0], 'depth': depth,
                'outer': [list(c) for c in s.exterior.coords],
                'holes': [[list(c) for c in r.coords] for r in s.interiors],
            })
    return parts

def ik_of(ob):
    out = []
    pose = ob.get_pointer(b'pose')
    ch = pose.get_pointer((b'chanbase', b'first')) if pose else None
    while ch:
        c = ch.get_pointer((b'constraints', b'first'))
        while c:
            if c.get(b'type') == 3:
                data = c.get_pointer(b'data')
                rec = {'bone': ch.get(b'name').decode()}
                try:
                    rec['subtarget'] = data.get(b'subtarget').decode()
                    rec['polesubtarget'] = data.get(b'polesubtarget').decode()
                    rec['chain'] = data.get(b'rootbone')
                except Exception as e:
                    rec['err'] = str(e)
                out.append(rec)
            c = c.get_pointer(b'next')
        ch = ch.get_pointer(b'next')
    return out

def extract(fn, armatures):
    bf = blendfile.open_cached(Path(fn))
    obs = {o.get((b'id', b'name')).decode()[2:]: o for o in bf.find_blocks_from_code(b'OB')}
    res = []
    for arm_name, meshes, label in armatures:
        ob = obs[arm_name]
        bones = bones_of(bf, ob)
        parts = []
        for mn in meshes:
            parts += mesh_parts(bf, obs[mn], default_bone='Cabeza' if 'Hair' in mn else bones[0]['name'])
        res.append({'label': label, 'armature': arm_name, 'bones': bones, 'parts': parts, 'ik': ik_of(ob)})
    return res

if __name__ == '__main__':
    d = Path(sys.argv[1])
    data = extract(str(d / 'chars.blend'), [
        ('Stickman_Armature', ['Stickman Body'], 'Stickman'),
        ('Stickman_Woman_Armature', ['Stickman Woman Body', 'Stickman Woman Hair'], 'Stickwoman'),
    ])
    bf2 = blendfile.open_cached(Path(d / 'STICKMANRIG.blend'))
    circles = [o.get((b'id', b'name')).decode()[2:] for o in bf2.find_blocks_from_code(b'OB') if o.get((b'id', b'name')).startswith(b'OBCircle')]
    data += extract(str(d / 'STICKMANRIG.blend'), [('Armature', circles, 'Stickman RIG 2')])
    for c in data:
        print(c['label'], 'bones', len(c['bones']), 'parts', len(c['parts']), 'ik', c['ik'])
        from collections import Counter
        print('   parts per bone', dict(Counter(p['bone'] for p in c['parts'])))
        print('   colors', sorted(set(tuple(round(v, 2) for v in p['color']) for p in c['parts'])))
        print('   holes', sum(len(p['holes']) for p in c['parts']), 'pts', sum(len(p['outer']) for p in c['parts']))
    json.dump(data, open(sys.argv[2], 'w'))
