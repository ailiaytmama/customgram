"""Players for Customgram. Ash: a worn vinyl record with a cigarette-holder tonearm. Pendant: an engraved silver disc around the raw stone.
Light stays still while the record turns, so the groove highlights are rendered apart from the label and dust that rotate."""
import sys;sys.path.insert(0,'/home/claude/r')
from metal import *
import numpy as np
job=sys.argv[-1]
def lathe(prof,mat,n=256,name='l',fn=None):
    """prof: list of (radius,height); disc lies in XY and is seen from +Z"""
    v=[];f=[];m=len(prof)
    for i in range(n):
        a=2*math.pi*i/n
        for r,z in prof:
            dr,dz=(fn(r,a,z) if fn else (0,0));v.append(((r+dr)*math.cos(a),(r+dr)*math.sin(a),z+dz))
    for i in range(n):
        for j in range(m-1):f.append((i*m+j,((i+1)%n)*m+j,((i+1)%n)*m+j+1,i*m+j+1))
    return mesh(name,v,f,mat,True)
def top(s,scale):cam((0,0,12),(0,0,0),ortho=scale)
def studio(e=1.0):
    area((-4,5,5),(0,0,0),3,420*e);area((5,-3,4),(0,0,0),1.4,160*e,4);area((0,-6,3),(0,0,0),2,50*e)
if job=='vinyl':
    s=reset(900,900,140);world();s.world.node_tree.nodes['Background'].inputs[1].default_value=.25 if 'Background' in s.world.node_tree.nodes else .25;studio(.9)
    m,b=pbr('v',(.012,.012,.013),.22,0,Anisotropic=.85,Coat_Weight=.35,Coat_Roughness=.25)
    nt=m.node_tree;L=nt.links.new;tg=nt.nodes.new('ShaderNodeTangent');tg.direction_type='RADIAL';tg.axis='Z';L(tg.outputs[0],b.inputs['Tangent'])
    prof=[(3.98,-.05),(4.0,0),(3.96,.03),(3.84,.03)];r=3.84;rng=np.random.default_rng(3);gaps=[3.05,2.55,2.02]
    while r>1.5:
        g=any(abs(r-x)<.035 for x in gaps);prof+=[(r,.03 if g else .016),(r-.011,.03 if g else .036)];r-=.022
    prof+=[(1.48,.03),(1.36,.03)];lathe(prof,m,360);top(s,8.3);render('/home/claude/r/play/vinyl.png')
if job=='label':
    # paper label with a coffee ring and wear; turns with the record. Its own drawing: a street seen through rain.
    s=reset(420,420,120);studio(.7);s.world.node_tree.nodes['Background'].inputs[1].default_value=.35 if 'Background' in s.world.node_tree.nodes else .35
    m,b=pbr('p',(.62,.61,.59),.8);n=bump(m,b,18,.25,.02);nt=m.node_tree;L=nt.links.new;tc=nt.nodes.new('ShaderNodeTexCoord')
    ns=nt.nodes.new('ShaderNodeTexNoise');ns.inputs['Scale'].default_value=1.7;ns.inputs['Detail'].default_value=9;L(tc.outputs['Object'],ns.inputs['Vector']);cr=nt.nodes.new('ShaderNodeValToRGB');cr.color_ramp.elements[0].position=.3;cr.color_ramp.elements[0].color=(.2,.2,.2,1);cr.color_ramp.elements[1].position=.62;cr.color_ramp.elements[1].color=(.72,.71,.69,1);L(ns.outputs[0],cr.inputs[0]);L(cr.outputs[0],b.inputs['Base Color'])
    lathe([(1.36,.0),(1.36,.05),(.13,.05),(.13,-.1)],m,200)
    dk,_=pbr('ink',(.02,.02,.02),.6);
    for r0,r1 in((1.30,1.285),(.62,.61),(1.22,1.217)):lathe([(r0,.053),(r1,.053)],dk,200)
    rnd=random.Random(5)
    for i in range(26):
        x=-1.0+i*.08;h=.25+rnd.random()*.55
        if x*x+.2>1.35:continue
        mesh('t',[(x,-.95+abs(x)*.25,.053),(x+.066,-.95+abs(x)*.25,.053),(x+.066,-.95+h,.053),(x,-.95+h,.053)],[(0,1,2,3)],dk)
    em,_=pbr('e',(1,.25,.05),.5,0,Emission_Strength=3);_.inputs['Emission Color'].default_value=(1,.22,.03,1)
    lathe([(.0,.056),(.05,.056)],em,40).location=(.55,.55,0)
    spd=silver();lathe([(.0,.22),(.05,.22),(.09,.16),(.09,.0)],spd,80);cam((0,0,12),(0,0,0),ortho=2.8);render('/home/claude/r/play/label.png')
if job=='arm':
    # tonearm: silver tube, counterweight, and a cigarette for a head
    s=reset(420,980,130);world();studio(.8);lt=silver();dk=silver(True)
    def tube(p,r,mat,cap=True):
        c=bpy.data.curves.new('c','CURVE');c.dimensions='3D';c.bevel_depth=r;c.bevel_resolution=8;c.use_fill_caps=cap;sp=c.splines.new('NURBS' if len(p)>3 else 'POLY');sp.points.add(len(p)-1)
        for q,a in zip(sp.points,p):q.co=(*a,1)
        sp.use_endpoint_u=True;sp.order_u=3;c.materials.append(mat);return link(bpy.data.objects.new('c',c))
    base=lathe([(.62,-.1),(.62,.12),(.52,.2),(.3,.2),(.3,.42),(.24,.5),(0,.5)],dk,120);base.location=(.55,3.2,0)
    tube([(.55,4.2,.55),(.55,3.2,.55),(.55,1.2,.55),(.50,-.6,.55),(.1,-2.1,.5),(-.35,-3.1,.42)],.085,lt);w=tube([(.55,3.75,.55),(.55,4.35,.55)],.27,dk);tube([(.55,3.72,.55),(.55,3.66,.55)],.29,lt)
    pap,pb=pbr('pap',(.78,.78,.77),.75);bump(pap,pb,14,.15,.02);d=Vector((-.45,-1.0,-.08)).normalized();a=Vector((-.35,-3.1,.42));sp,_=pbr('fil',(.33,.33,.33),.8)
    tube([tuple(a-d*.15),tuple(a+d*.25)],.135,sp);tube([tuple(a+d*.25),tuple(a+d*.95)],.128,pap);em,eb=pbr('em',(.05,.05,.05),.9,0,Emission_Strength=2.2);eb.inputs['Emission Color'].default_value=(1,.2,.03,1);tube([tuple(a+d*.95),tuple(a+d*1.03)],.126,em);ash,ab=pbr('ash',(.3,.3,.3),1);bump(ash,ab,16,.9,.06);tube([tuple(a+d*1.03),tuple(a+d*1.2)],.118,ash)
    c=cam((0,0,14),(0,0,0),ortho=9.8);render('/home/claude/r/play/arm.png')
if job.startswith('disc'):
    # engraved silver disc, 24-fold: 10 frames cover one step of the pattern, then it repeats
    s=reset(700,700,60);world();studio(1.0);lt=silver();dk=silver(True);N=24
    def orn(r,a,z):
        if 1.75<r<3.55:
            u=(r-1.75)/1.8;w=math.cos(N*a+3.2*math.sin(u*3.14)*1.4);w2=math.cos(N*a-3.2*math.sin(u*3.14)*1.4+3.14);h=max(0,w)**1.5*.16+max(0,w2)**6*.10;return 0,h*math.sin(u*3.14)**.6
        if 3.62<r<3.95:return .06*math.cos(N*2*a),.03*math.cos(N*2*a)
        return 0,0
    prof=[(4.0,-.2),(4.0,.0),(3.95,.10),(3.8,.12),(3.62,.12),(3.58,.02)]+[(3.55-1.8*i/60,.03) for i in range(61)]+[(1.70,.03),(1.64,.16),(1.5,.2),(1.38,.14),(1.34,-.1),(1.2,-.2)]
    d=lathe(prof,lt,960,fn=orn);back=lathe([(1.4,-.22),(0,-.22)],dk,80);fr=range(10) if job=='disc' else [0]
    for i in fr:d.rotation_euler=(0,0,2*math.pi/N*i/10);top(s,8.3);render('/home/claude/r/play/d%02d.png'%i)
