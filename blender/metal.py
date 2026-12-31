import sys;sys.path.insert(0,'/home/claude/r')
from com import *
def world():
    nt=bpy.context.scene.world.node_tree;bg=[n for n in nt.nodes if n.type=='BACKGROUND'][0]
    tc=nt.nodes.new('ShaderNodeTexCoord');w=nt.nodes.new('ShaderNodeTexNoise');w.inputs['Scale'].default_value=2.2
    r=nt.nodes.new('ShaderNodeValToRGB');r.color_ramp.elements[0].position=.46;r.color_ramp.elements[1].position=.66
    r.color_ramp.elements[0].color=(.012,.016,.028,1);r.color_ramp.elements[1].color=(.75,.82,1,1)
    nt.links.new(tc.outputs['Generated'],w.inputs['Vector']);nt.links.new(w.outputs[0],r.inputs[0]);nt.links.new(r.outputs[0],bg.inputs[0]);bg.inputs[1].default_value=.7
def silver(dark=False):
    m,b=pbr('s',(.62,.65,.7) if not dark else (.2,.215,.25),.27 if not dark else .42,1)
    n=bump(m,b,9 if dark else 24,.35 if dark else .16,.05 if dark else .01);return m
def stadium(L,R,d,mat):
    c=bpy.data.curves.new('l','CURVE');c.dimensions='3D';c.bevel_depth=d;c.bevel_resolution=5
    s=c.splines.new('POLY');p=[]
    for i in range(17):a=-math.pi/2+math.pi*i/16;p.append((L+R*math.cos(a),R*math.sin(a),0))
    for i in range(17):a=math.pi/2+math.pi*i/16;p.append((-L+R*math.cos(a),R*math.sin(a),0))
    s.points.add(len(p)-1)
    for q,a in zip(s.points,p):q.co=(*a,1)
    s.use_cyclic_u=True;c.materials.append(mat);return c
def links(pts,mat,L=.07,R=.075,d=.026):
    """place alternating links along polyline in XZ plane"""
    c=stadium(L,R,d,mat);pitch=2*(L+R)-2*d-.012;acc=0;nxt=0;k=0
    for a,b in zip(pts,pts[1:]):
        a,b=Vector(a),Vector(b);acc+=(b-a).length
        if acc>=nxt:
            x=(b-a).normalized();y=Vector((0,1,0));z=x.cross(y)
            M=Matrix((x,y,z)).transposed().to_4x4()@Matrix.Rotation(math.radians(45+90*(k%2)),4,'X')
            o=link(bpy.data.objects.new('l',c));o.matrix_world=Matrix.Translation(b)@M;k+=1;nxt+=pitch
    return pitch
def pendant(cx,cz,s,seed=3):
    rnd=random.Random(seed);dk=silver(True);lt=silver()
    # jagged cast-silver collar, swept around an irregular outline
    N,Mn=150,18;v=[];f=[]
    def outl(a):
        r=1+.10*math.sin(2*a+.6)+.07*math.sin(3*a+1.9)+.05*math.sin(5*a+.4)
        return Vector((.66*r*math.cos(a),0,.98*r*math.sin(a)))
    for i in range(N):
        a=2*math.pi*i/N;c=outl(a);n=Vector((math.cos(a),0,math.sin(a)))
        for j in range(Mn):
            t=2*math.pi*j/Mn;p=c+n*math.cos(t)*.2+Vector((0,-1,0))*math.sin(t)*.2
            q=noise.noise(p*3.1+Vector((seed,0,0)))*.17+noise.noise(p*8)*.075+abs(noise.noise(p*5.3))*.08
            p+= (n*math.cos(t)+Vector((0,-1,0))*math.sin(t))*q
            v.append((cx+p.x*s,p.y*s,cz+p.z*s));f.append((i*Mn+j,((i+1)%N)*Mn+j,((i+1)%N)*Mn+(j+1)%Mn,i*Mn+(j+1)%Mn))
    mesh('col',v,f,dk,True)
    # raw stone: cluster of faceted crystals
    m,b=pbr('ruby',(.2,.002,.008),.08,0,Transmission_Weight=.5,IOR=1.7,Coat_Weight=.7,Emission_Strength=.035)
    b.inputs['Emission Color'].default_value=(.6,.0,.02,1);bump(m,b,5,.25,.04)
    import bmesh
    def rock(x,y,z,sx,sy,sz,sub):
        bm=bmesh.new();bmesh.ops.create_icosphere(bm,subdivisions=sub,radius=1)
        for q in bm.verts:q.co*=1+rnd.uniform(-.13,.13)
        me=bpy.data.meshes.new('r');bm.to_mesh(me);me.materials.append(m)
        o=link(bpy.data.objects.new('r',me));o.location=(cx+x*s,y*s,cz+z*s);o.scale=(sx*s,sy*s,sz*s);o.rotation_euler=(0,rnd.uniform(-.3,.3),0)
    rock(0,.02,0,.6,.4,.92,2);rock(-.18,-.2,.3,.27,.2,.42,1);rock(.17,-.22,-.22,.27,.22,.45,1);rock(.16,-.2,.42,.18,.16,.28,1);rock(-.2,-.2,-.38,.2,.16,.34,1)
    return lt
def lights():
    area((-3,-4,4),(0,0,0),2.2,300,col=(.85,.92,1));area((4,-2,1),(0,0,0),1,150,3,(.7,.82,1));area((0,-5,-3),(0,0,0),1.5,70);area((0,3,3),(0,0,0),3,220,col=(.8,.88,1))
job=sys.argv[-1]
if job in('neckc','neckp'):
    reset(1236,900,110);world();lights();lt=silver();W=4.12
    if job=='neckc':
        pts=[]
        for i in range(1201):
            x=-2.4+4.8*i/1200;z=1.62-1.18*math.cos(x/2.4*math.pi/2)**1.25;pts.append((x,0,z))
        links(pts,lt)
    else:
        pendant(0,-.42,.62)
        o=link(bpy.data.objects.new('bail',stadium(.05,.1,.036,lt)));o.location=(0,0,.33);o.rotation_euler=(0,math.pi/2,math.pi/2)
    cam((0,-8,.1),(0,0,.1),ortho=W);render('/home/claude/r/%s.png'%job)
if job=='gem':
    reset(420,520,130);world();lights();pendant(0,0,1);cam((0,-8,0),(0,0,0),ortho=3.0);render('/home/claude/r/gem.png')
if job=='chain':
    reset(90,900,90);world();lights();lt=silver();L,R,d=.07,.075,.026;p=2*(L+R)-2*d-.012
    n=20;links([(0,0,-3+i*.002) for i in range(3001)],lt)
    cam((0,-8,0),(0,0,0),ortho=p*n);bpy.context.scene.render.resolution_y=1500;render('/home/claude/r/chain.png')
if job=='ring':
    reset(300,300,110);world();lights();dk=silver();N,M=160,16;v=[];f=[]
    for i in range(N):
        a=2*math.pi*i/N;n=Vector((math.cos(a),0,math.sin(a)))
        for j in range(M):
            t=2*math.pi*j/M;e=n*math.cos(t)+Vector((0,-1,0))*math.sin(t);p=n+e*.085;p+=e*(noise.noise(p*4)*.05+noise.noise(p*11)*.03);v.append(p[:]);f.append((i*M+j,((i+1)%N)*M+j,((i+1)%N)*M+(j+1)%M,i*M+(j+1)%M))
    mesh('ring',v,f,dk,True);cam((0,-8,0),(0,0,0),ortho=2.4);render('/home/claude/r/ring.png')
if job=='cig':
    reset(1560,300,130);bg=[n for n in bpy.context.scene.world.node_tree.nodes if n.type=='BACKGROUND'][0];bg.inputs[0].default_value=(.8,.8,.8,1);bg.inputs[1].default_value=.55
    area((-2,-4,5),(0,0,0),4,420);area((3,-3,-3),(0,0,0),2,40)
    def tube(x0,x1,r,mat,jit=0,n=80,seed=0,cap=True,rf=None):
        v=[];f=[];M=64
        for i in range(n+1):
            x=x0+(x1-x0)*i/n
            for j in range(M):
                a=2*math.pi*j/M;rr=(rf(i/n) if rf else r);q=Vector((x*5,math.cos(a)*3+seed,math.sin(a)*3));k=1+jit*(noise.noise(q)+.7*noise.noise(q*2.7)+.4*noise.noise(q*7))
                v.append((x,math.cos(a)*rr*k,math.sin(a)*rr*k))
        for i in range(n):
            for j in range(M):f.append((i*M+j,i*M+(j+1)%M,(i+1)*M+(j+1)%M,(i+1)*M+j))
        if cap:f.append(tuple(range(M))[::-1]);f.append(tuple(n*M+j for j in range(M)))
        return mesh('t',v,f,mat,True)
    R=.5
    pap,b=pbr('paper',(.86,.86,.86),.75);n=bump(pap,b,14,.16,.02)
    nt=pap.node_tree;wv=nt.nodes.new('ShaderNodeTexWave');wv.inputs['Scale'].default_value=5;mr=nt.nodes.new('ShaderNodeMapRange');mr.inputs['To Min'].default_value=.80;mr.inputs['To Max'].default_value=.9;tc=nt.nodes.new('ShaderNodeTexCoord')
    nt.links.new(tc.outputs['Object'],wv.inputs['Vector']);nt.links.new(wv.outputs[1],mr.inputs[0]);cc=nt.nodes.new('ShaderNodeCombineColor')
    for q in range(3):nt.links.new(mr.outputs[0],cc.inputs[q])
    nt.links.new(cc.outputs[0],b.inputs['Base Color'])
    fil,b2=pbr('filter',(.3,.3,.3),.7);nt=fil.node_tree;ns=nt.nodes.new('ShaderNodeTexNoise');ns.inputs['Scale'].default_value=26;cr=nt.nodes.new('ShaderNodeValToRGB');cr.color_ramp.elements[0].position=.36;cr.color_ramp.elements[0].color=(.5,.5,.5,1);cr.color_ramp.elements[1].position=.44;cr.color_ramp.elements[1].color=(.2,.2,.2,1)
    tc=nt.nodes.new('ShaderNodeTexCoord');nt.links.new(tc.outputs['Object'],ns.inputs['Vector']);nt.links.new(ns.outputs[0],cr.inputs[0]);nt.links.new(cr.outputs[0],b2.inputs['Base Color'])
    tube(-3.85,-2.55,R*1.012,fil);blk,_=pbr('band',(.05,.05,.05),.4);tube(-2.55,-2.49,R*1.014,blk)
    tube(-2.5,2.52,R,pap,.004)
    char,_=pbr('char',(.05,.05,.05),.95);tube(2.47,2.80,R,char,.035,rf=lambda t:R*(1.004-.03*t))
    ash,b3=pbr('ash',(.42,.42,.42),1);nt=ash.node_tree
    ns=nt.nodes.new('ShaderNodeTexNoise');ns.inputs['Scale'].default_value=13;ns.inputs['Detail'].default_value=8;cr=nt.nodes.new('ShaderNodeValToRGB');cr.color_ramp.elements[0].position=.4;cr.color_ramp.elements[0].color=(.02,.02,.02,1);cr.color_ramp.elements[1].position=.62;cr.color_ramp.elements[1].color=(.4,.4,.4,1)
    tc=nt.nodes.new('ShaderNodeTexCoord');nt.links.new(tc.outputs['Object'],ns.inputs['Vector']);nt.links.new(ns.outputs[0],cr.inputs[0]);nt.links.new(cr.outputs[0],b3.inputs['Base Color'])
    em=nt.nodes.new('ShaderNodeValToRGB');em.color_ramp.elements[0].position=.33;em.color_ramp.elements[0].color=(1,1,1,1);em.color_ramp.elements[1].position=.385;em.color_ramp.elements[1].color=(0,0,0,1);nt.links.new(ns.outputs[0],em.inputs[0]);nt.links.new(em.outputs[0],b3.inputs['Emission Color']);b3.inputs['Emission Strength'].default_value=7
    tube(2.56,3.72,R,ash,.17,n=120,seed=4,rf=lambda t:R*(.97-.12*t-.55*max(0,t-.72)**1.4*3))
    cam((0,-8,0),(0,0,0),ortho=7.8);render('/home/claude/r/cig.png')
