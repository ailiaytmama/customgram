import sys;sys.path.insert(0,'/home/claude/r')
from com import *
from bpy import data as D
q=sys.argv[-1]=='full'
s=reset(824,1784,56 if q else 16,False)
if not q:s.render.resolution_percentage=45
rnd=random.Random(11)
FOG=(.60,.60,.60);K=.0135
w=s.world.node_tree;bg=[n for n in w.nodes if n.type=='BACKGROUND'][0];bg.inputs[0].default_value=(*FOG,1);bg.inputs[1].default_value=1.05
def fog(m):
    nt=m.node_tree;out=[n for n in nt.nodes if n.type=='OUTPUT_MATERIAL'][0];src=out.inputs[0].links[0].from_socket
    cd=nt.nodes.new('ShaderNodeCameraData');mt=nt.nodes.new('ShaderNodeMath');mt.operation='MULTIPLY';mt.inputs[1].default_value=-K
    ex=nt.nodes.new('ShaderNodeMath');ex.operation='EXPONENT';sb=nt.nodes.new('ShaderNodeMath');sb.operation='SUBTRACT';sb.inputs[0].default_value=1
    lp=nt.nodes.new('ShaderNodeLightPath');mu=nt.nodes.new('ShaderNodeMath');mu.operation='MULTIPLY'
    e=nt.nodes.new('ShaderNodeEmission');e.inputs[0].default_value=(*FOG,1);e.inputs[1].default_value=1.0;mx=nt.nodes.new('ShaderNodeMixShader')
    L=nt.links.new;L(cd.outputs['View Distance'],mt.inputs[0]);L(mt.outputs[0],ex.inputs[0]);L(ex.outputs[0],sb.inputs[1]);L(sb.outputs[0],mu.inputs[0]);L(lp.outputs['Is Camera Ray'],mu.inputs[1])
    L(mu.outputs[0],mx.inputs[0]);L(src,mx.inputs[1]);L(e.outputs[0],mx.inputs[2]);L(mx.outputs[0],out.inputs[0]);return m
def wall(v,tile):
    m,b=pbr('wall',(v,v,v),.8);nt=m.node_tree;L=nt.links.new
    tc=nt.nodes.new('ShaderNodeTexCoord');mp=nt.nodes.new('ShaderNodeMapping');mp.inputs['Scale'].default_value=(1.3,1.3,.13)
    n=nt.nodes.new('ShaderNodeTexNoise');n.inputs['Scale'].default_value=1.4;n.inputs['Detail'].default_value=9;n.inputs['Roughness'].default_value=.65
    r=nt.nodes.new('ShaderNodeMapRange');r.inputs['From Min'].default_value=.3;r.inputs['From Max'].default_value=.68;r.inputs['To Min'].default_value=v*.35;r.inputs['To Max'].default_value=v*1.15
    c=nt.nodes.new('ShaderNodeCombineColor');L(tc.outputs['Object'],mp.inputs[0]);L(mp.outputs[0],n.inputs['Vector']);L(n.outputs[0],r.inputs[0])
    for i in range(3):L(r.outputs[0],c.inputs[i])
    L(c.outputs[0],b.inputs['Base Color'])
    if tile:
        # tiled facade relief, projected on the YZ plane
        sp=nt.nodes.new('ShaderNodeSeparateXYZ');cb=nt.nodes.new('ShaderNodeCombineXYZ');L(tc.outputs['Object'],sp.inputs[0]);L(sp.outputs[1],cb.inputs[0]);L(sp.outputs[2],cb.inputs[1])
        br=nt.nodes.new('ShaderNodeTexBrick');br.inputs['Scale'].default_value=2.4;br.inputs['Mortar Size'].default_value=.02;L(cb.outputs[0],br.inputs['Vector'])
        u=nt.nodes.new('ShaderNodeBump');u.inputs['Strength'].default_value=.5;u.inputs['Distance'].default_value=.02;u.invert=True;L(br.outputs[1],u.inputs['Height']);L(u.outputs[0],b.inputs['Normal'])
    return fog(m)
def simple(v,r=.6,metal=0,e=0):
    m,b=pbr('m',(v,v,v),r,metal)
    if e:b.inputs['Emission Color'].default_value=(1,1,1,1);b.inputs['Emission Strength'].default_value=e
    return fog(m)
walls=[wall(v,t) for v,t in [(.34,1),(.2,0),(.46,1),(.13,1),(.28,0),(.4,0)]]
glass=simple(.015,.07);lit=[simple(.7,.6,0,x) for x in(.9,1.7)];frame=simple(.07,.4,.6);conc=simple(.3,.85);dark=simple(.03,.6);acm=simple(.5,.5);cur=simple(.32,.9)
white=simple(.8,.5,0,1.5);offw=simple(.55,.6,0,.25);ink=simple(.01,.6);cable=simple(.01,.7)
class B:
    def __init__(s):s.v=[];s.f=[];s.m=[]
    def box(s,x0,x1,y0,y1,z0,z1,mi):
        a=len(s.v);s.v+=[(x,y,z) for x in(x0,x1) for y in(y0,y1) for z in(z0,z1)]
        for f in((0,1,3,2),(4,6,7,5),(0,4,5,1),(2,3,7,6),(0,2,6,4),(1,5,7,3)):s.f.append(tuple(a+i for i in f));s.m.append(mi)
    def done(s,mats):
        o=mesh('b',s.v,s.f)
        for m in mats:o.data.materials.append(m)
        o.data.polygons.foreach_set('material_index',s.m);return o
font=D.fonts.load('/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc')
def text(t,loc,size,mat,rot,vert=True,sp=.76):
    c=D.curves.new('t','FONT');c.font=font;c.body="\n".join(t) if vert else t;c.size=size;c.align_x='CENTER';c.align_y='CENTER';c.space_line=sp;c.extrude=.01;c.materials.append(mat)
    o=link(D.objects.new('t',c));o.location=loc;o.rotation_euler=rot;return o
W=["酒場","喫茶店","質屋","薬局","書店","旅館","麺処","理髪店","煙草","写真館","時計","古書","雀荘","歯科"]
def sign(side,x,y,z,word):
    n=len(word);sz=rnd.choice([.8,.95,1.1]);h=n*sz*1.12+.5;wd=sz*1.25;inv=rnd.random()<.45
    b=B();x0,x1=(x+.25,x+.25+wd) if side<0 else (x-.25-wd,x-.25)
    b.box(x0-.05,x1+.05,y-.17,y+.17,z-.05,z+h+.05,1);b.box(x0,x1,y-.19,y+.19,z,z+h,0)
    for zz in(z+.3,z+h-.3):b.box(min(x,x0),max(x,x1),y-.03,y+.03,zz-.03,zz+.03,1)
    b.done([ink if inv else rnd.choice([white,white,offw]),frame]);text(word,((x0+x1)/2,y-.21,z+h/2),sz*1.32,white if inv else ink,(math.pi/2,0,0))
def building(side,y0,y1,x,H,wm):
    """facade at x; side -1 = left of street"""
    b=B();out=-side;fl=3.15
    X=lambda a,c:(min(x+out*a,x+out*c),max(x+out*a,x+out*c))
    b.box(*X(-9,-.35),y0,y1,0,H,5)       # core behind windows
    nf=int(H//fl);st=rnd.choice([0,1,2]);n=max(2,int((y1-y0)/rnd.uniform(1.7,2.5)));cw=(y1-y0)/n
    b.box(*X(-.35,.0),y0,y1,H-.9,H,0);b.box(*X(-.4,.12),y0-.02,y1+.02,H-.12,H+.12,2)
    for f in range(1,nf+1):
        z=f*fl+.6
        if z+fl>H+.7:break
        b.box(*X(-.35,0),y0,y1,z-1.05,z,0)          # spandrel
        if st!=1:b.box(*X(-.02,.10),y0,y1,z-.1,z,2)
        for i in range(n):
            ya=y0+i*cw;p=.16 if st else .3
            b.box(*X(-.35,.05 if st==2 else 0),ya-p/2,ya+p/2,z,z+fl-1.05,0)
            mi=5
            r=rnd.random();mi=6 if r<.09 else 7 if r<.14 else 8 if r<.3 else 5
            b.box(*X(-.33,-.24),ya+p/2,ya+cw-p/2,z,z+fl-1.05,mi)
            for yy in(ya+p/2,ya+cw/2,ya+cw-p/2-.05):b.box(*X(-.25,-.18),yy,yy+.05,z,z+fl-1.05,3)
            b.box(*X(-.25,-.17),ya,ya+cw,z,z+.06,3);b.box(*X(-.25,-.17),ya,ya+cw,z+1.35,z+1.4,3)
            if rnd.random()<.24:
                b.box(*X(.02,.42),ya+.35,ya+1.15,z-.72,z-.1,4);b.box(*X(.42,.44),ya+.45,ya+.9,z-.66,z-.16,3);b.box(*X(.0,.45),ya+.3,ya+1.2,z-.78,z-.72,3)
    b.box(*X(-.35,0),y1-.25,y1,0,H,0);b.box(*X(-.35,0),y0,y0+.25,0,H,0)
    # shopfront
    b.box(*X(-.33,-.1),y0+.25,y1-.25,0,2.7,rnd.choice([6,5,5,8]));b.box(*X(-.35,.15),y0,y1,2.7,3.7,rnd.choice([0,3,9]));b.box(*X(.0,1.0),y0+.4,y1-.4,2.55,2.66,3)
    for i in range(n*2):b.box(*X(-.12,-.04),y0+i*cw/2,y0+i*cw/2+.07,0,2.7,3)
    yy=rnd.uniform(y0+.4,y1-.4);b.box(*X(.02,.14),yy,yy+.12,0,H,3)      # drain pipe
    for _ in range(3):                                                    # roof plant
        a=rnd.uniform(y0,y1-2);d=rnd.uniform(1,3);b.box(*X(-5,-1.5),a,a+d,H,H+rnd.uniform(.8,3),rnd.choice([2,4]))
    if rnd.random()<.5:
        for k in range(5):b.box(*X(-.5,-.42),y0+1+k*.9,y0+1.06+k*.9,H,H+3.4,3);b.box(*X(-.5,-.42),y0+1,y0+4.7,H+.6*k+.5,H+.6*k+.56,3)
    b.done([wm,frame,conc,frame,acm,glass,lit[0],lit[1],cur,offw])
    z=rnd.uniform(4,5.5)
    for _ in range(rnd.choice([1,2,2])):
        wd=rnd.choice(W);sign(side,x,rnd.uniform(y0+.2,y0+1.4),z,wd);z+=len(wd)*1.2+rnd.uniform(1.2,3)
        if z>H-3:break
for side in(-1,1):
    y=1.0 if side<0 else 3;pv=None
    while y<115:
        l=rnd.uniform(6,11.5);H=rnd.uniform(15,34);m=rnd.choice([w for w in walls if w!=pv]);pv=m
        building(side,y,y+l-.12,side*(5.1+rnd.uniform(0,.5)),H,m);y+=l
# ground: wet asphalt with puddles
g,b=pbr('road',(.035,)*3,.4);nt=g.node_tree;L=nt.links.new;tc=nt.nodes.new('ShaderNodeTexCoord')
n=nt.nodes.new('ShaderNodeTexNoise');n.inputs['Scale'].default_value=.42;n.inputs['Detail'].default_value=5;L(tc.outputs['Object'],n.inputs['Vector'])
r=nt.nodes.new('ShaderNodeMapRange');r.inputs['From Min'].default_value=.46;r.inputs['From Max'].default_value=.6;r.inputs['To Min'].default_value=.03;r.inputs['To Max'].default_value=.42;L(n.outputs[0],r.inputs[0]);L(r.outputs[0],b.inputs['Roughness'])
n2=nt.nodes.new('ShaderNodeTexNoise');n2.inputs['Scale'].default_value=38;L(tc.outputs['Object'],n2.inputs['Vector']);u=nt.nodes.new('ShaderNodeBump');u.inputs['Distance'].default_value=.012
r2=nt.nodes.new('ShaderNodeMapRange');r2.inputs['From Min'].default_value=.46;r2.inputs['From Max'].default_value=.6;r2.inputs['To Max'].default_value=.55;L(n.outputs[0],r2.inputs[0]);L(r2.outputs[0],u.inputs['Strength']);L(n2.outputs[0],u.inputs['Height']);L(u.outputs[0],b.inputs['Normal']);fog(g)
mesh('road',[(-30,-10,0),(30,-10,0),(30,300,0),(-30,300,0)],[(0,1,2,3)],g)
pv=B()
for sd in(-1,1):
    a,c=sorted((sd*3.6,sd*5.3));pv.box(a,c,-10,200,0,.14,0)
for i in range(40):pv.box(-3.2,-3.08,i*4.0,i*4+4,.002,.006,1);pv.box(3.08,3.2,i*4.,i*4+4,.002,.006,1)
pv.done([conc,simple(.55,.7)])
# poles, transformers and cables
def pole(x,y):
    p=B();p.box(x-.13,x+.13,y-.13,y+.13,0,10.5,0)
    for z in(9.9,9.2,7.6):p.box(x-.95,x+.95,y-.05,y+.05,z,z+.1,1)
    p.box(x-.75,x-.25,y-.3,y+.25,8,9,2);p.box(x+.25,x+.7,y-.25,y+.25,8.05,8.8,2);p.done([conc,frame,acm])
def wire(a,c,sag,r=.018):
    cu=D.curves.new('w','CURVE');cu.dimensions='3D';cu.bevel_depth=r;sp=cu.splines.new('POLY');sp.points.add(24)
    for i in range(25):t=i/24;p=Vector(a).lerp(Vector(c),t);sp.points[i].co=(p.x,p.y,p.z-sag*4*t*(1-t),1)
    cu.materials.append(cable);link(D.objects.new('w',cu))
P=[(-3.75,9),(-3.75,33),(-3.75,57),(-3.75,84)];Q=[(3.8,20),(3.8,46),(3.8,72)]
for p in P+Q:pole(*p)
for A in(P,Q):
    A=[(A[0][0],A[0][1]-26)]+A
    for a,c in zip(A,A[1:]):
        for z in(9.95,9.25,7.65):
            for dx in(-.85,-.3,.35,.85):wire((a[0]+dx,a[1],z),(c[0]+dx,c[1],z),rnd.uniform(.5,1.1))
for _ in range(11):
    p=rnd.choice(P+Q);sd=rnd.choice((-1,1));wire((p[0],p[1],rnd.choice([9.9,7.7])),(sd*5.2,p[1]+rnd.uniform(-7,7),rnd.uniform(6,11)),.5,.014)
# lone figure with an umbrella far down the street
def lathe(pr,x,y,mat,n=20):
    v=[(x+r*math.cos(2*math.pi*i/n),y+r*.7*math.sin(2*math.pi*i/n),z) for r,z in pr for i in range(n)]
    mesh('f',v,[(j*n+i,j*n+(i+1)%n,(j+1)*n+(i+1)%n,(j+1)*n+i) for j in range(len(pr)-1) for i in range(n)],mat,True)
fx,fy=.9,19
for d in(-.1,.1):lathe([(.05,0),(.075,.1),(.085,.8),(.1,.95)],fx+d,fy+d,dark)
lathe([(.21,.55),(.2,.9),(.2,1.2),(.24,1.42),(.1,1.52),(.07,1.56)],fx,fy,dark);lathe([(.02,1.53),(.1,1.6),(.115,1.7),(.08,1.8),(.0,1.83)],fx,fy,dark)
lathe([(.72,1.86),(.62,2.0),(.36,2.14),(.0,2.2)],fx+.1,fy,dark);lathe([(.012,1.1),(.012,2.2)],fx+.2,fy-.1,frame)
sun=D.lights.new('s','SUN');sun.energy=.5;sun.angle=1.2;so=link(D.objects.new('s',sun));so.rotation_euler=(.5,.35,0)
c=cam((-.5,-3.2,1.65),(.35,20,5.6),lens=25);c.data.sensor_fit='VERTICAL';c.data.sensor_height=36;c.data.lens=23
render('/home/claude/r/street.png')
