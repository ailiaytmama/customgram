"""Ash column gives way: it sags, cracks into Voronoi chunks, sheds flakes and falls."""
import sys;sys.path.insert(0,'/home/claude/r')
from cig2 import *
import bmesh
from mathutils import Euler,Quaternion
rng=np.random.default_rng(9);LEN=2.1;R=.93;W2=H2=420;F=26
stage(W2,H2,40,0,W2/PX)
m,b=pbr('ash',(.3,.3,.3),.95);nt=m.node_tree;L=nt.links.new;tc=nt.nodes.new('ShaderNodeTexCoord')
n=nt.nodes.new('ShaderNodeTexNoise');n.inputs['Scale'].default_value=5.5;n.inputs['Detail'].default_value=9;n.inputs['Roughness'].default_value=.7;L(tc.outputs['Object'],n.inputs['Vector'])
r=nt.nodes.new('ShaderNodeValToRGB');r.color_ramp.elements[0].position=.36;r.color_ramp.elements[0].color=(.05,.05,.05,1);r.color_ramp.elements[1].position=.66;r.color_ramp.elements[1].color=(.55,.55,.55,1);L(n.outputs[0],r.inputs[0]);L(r.outputs[0],b.inputs['Base Color'])
u=nt.nodes.new('ShaderNodeBump');u.inputs['Strength'].default_value=.9;u.inputs['Distance'].default_value=.05;L(n.outputs[0],u.inputs['Height']);L(u.outputs[0],b.inputs['Normal'])
K=46;pts=np.stack([rng.uniform(0,LEN,K),rng.uniform(-R,R,K),rng.uniform(-R,R,K)],1);pts=pts[np.hypot(pts[:,1],pts[:,2])<R*.98]
def cell(i):
    bm=bmesh.new();bmesh.ops.create_cone(bm,cap_ends=True,segments=40,radius1=R,radius2=R,depth=LEN,matrix=Matrix.Translation((LEN/2,0,0))@Matrix.Rotation(math.pi/2,4,'Y'))
    for j in np.argsort(np.linalg.norm(pts-pts[i],axis=1))[1:16]:
        a,c=Vector(pts[i]),Vector(pts[j]);r=bmesh.ops.bisect_plane(bm,geom=bm.verts[:]+bm.edges[:]+bm.faces[:],plane_co=(a+c)/2,plane_no=(c-a).normalized(),clear_outer=True)
        e=[x for x in r['geom_cut'] if isinstance(x,bmesh.types.BMEdge)]
        if e:bmesh.ops.holes_fill(bm,edges=e)
    if len(bm.verts)<4:return None
    bmesh.ops.triangulate(bm,faces=bm.faces[:]);
    for _ in range(3):bmesh.ops.subdivide_edges(bm,edges=[e for e in bm.edges if e.calc_length()>.09],cuts=1,use_grid_fill=False);bmesh.ops.triangulate(bm,faces=bm.faces[:])
    o=Vector(pts[i])
    for v in bm.verts:
        p=v.co.copy();k=noise.noise(p*3.3)*.07+noise.noise(p*8)*.045+noise.noise(p*17)*.025;v.co=(p-o)*(1+k*2.0/max(.25,(p-o).length)*.5)
    me=bpy.data.meshes.new('c');bm.to_mesh(me);me.materials.append(m);ob=link(bpy.data.objects.new('c',me));return ob
C=[(cell(i),pts[i]) for i in range(len(pts))];C=[c for c in C if c[0]]
fl=[]
for q in range(5):
    bm=bmesh.new();bmesh.ops.create_icosphere(bm,subdivisions=2,radius=1)
    for v in bm.verts:v.co*=1+noise.noise(v.co*1.8+Vector((q*7,0,0)))*.9;v.co.z*=.28
    me=bpy.data.meshes.new('f');bm.to_mesh(me);me.materials.append(m);fl.append(me)
Fk=[]
for _ in range(420):
    a=rng.uniform(0,2*np.pi);rr=R*np.sqrt(rng.uniform(.1,1.1));p=np.array([rng.uniform(0,LEN),rr*np.cos(a),rr*np.sin(a)]);o=link(bpy.data.objects.new('f',fl[rng.integers(5)]));s=.014+.05*rng.random()**3;o.scale=(s,s,s)
    Fk.append((o,p,rng.uniform(3,13),np.array([rng.normal(0,.7),0,rng.normal(.1,.6)]),rng.uniform(1.2,4.5),rng.normal(size=3)*9,rng.uniform(0,6)))
seed=[(rng.normal(size=3)*np.array([.55,.3,.45]),rng.normal(size=3)*4.5,rng.uniform(0,1.2)) for _ in C]
X0=-1.55;Z0=1.18;G_=15.0
def sag(p,t):
    """column bends at the ember before it lets go"""
    a=-.55*min(1,t/6)**2.2;c,s=math.cos(a),math.sin(a);x,z=p[0],p[2]+R*.6;return np.array([c*x-s*z,p[1],s*x+c*z-R*.6]),a
for i in range(F):
    for (o,p),(v,w,d) in zip(C,seed):
        q,a=sag(p,i);rel=4.5+d+1.6*(1-p[0]/LEN)
        t=max(0,(i-rel)/30);q=q+v*t*1.6+np.array([.25*t,0,-G_*t*t/2]);o.location=(q[0]+X0,q[1],q[2]+Z0);o.rotation_euler=Euler((w[0]*t,a*-1+w[1]*t,w[2]*t));k=max(.0,1-max(0,t-.25)*1.1);o.scale=(k,)*3;o.hide_render=bool(k<.05 or q[2]<-6)
    for o,p,t0,v,dr,w,ph in Fk:
        q,a=sag(p,min(i,t0));t=max(0,(i-t0)/30);o.hide_render=bool(t<=0)
        fall=-(G_/dr)*(t-(1-math.exp(-dr*t))/dr);q=q+v*(1-math.exp(-dr*t))/dr+np.array([.12*math.sin(9*t+ph)*t,0,fall]);o.location=(q[0]+X0,q[1],q[2]+Z0);o.rotation_euler=Euler(tuple(w*t+ph))
    render('/home/claude/r/fall/f%02d.png'%i)
