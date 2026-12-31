"""Burning cigarette for Customgram. Everything is geometry: paper, char, ember, ash are one displaced surface whose
relief and colour come from noise fixed to the cigarette, while the burn front travels through it."""
import sys;sys.path.insert(0,'/home/claude/r')
from com import *
import numpy as np
P=3.2;N=32;PX=90
rs=np.random.default_rng(5);perm=np.concatenate([rs.permutation(256)]*3);G=rs.normal(size=(256,3));G/=np.linalg.norm(G,axis=1)[:,None]
def pn(x,y,z,per=None):
    """Perlin noise, optionally periodic along x"""
    xi,yi,zi=[np.floor(a).astype(int) for a in(x,y,z)];xf,yf,zf=x-xi,y-yi,z-zi
    f=lambda t:t*t*t*(t*(t*6-15)+10);u,v,w=f(xf),f(yf),f(zf);out=0
    for i in(0,1):
        X=(xi+i)%per if per else (xi+i)
        for j in(0,1):
            for k in(0,1):
                h=perm[(perm[(perm[X&255]+yi+j)&255]+zi+k)&255];g=G[h]
                out=out+(u if i else 1-u)*(v if j else 1-v)*(w if k else 1-w)*(g[...,0]*(xf-i)+g[...,1]*(yf-j)+g[...,2]*(zf-k))
    return out*1.5
def fb(s,c,n,fx,fr,o=3,seed=0):
    r=0;a=1
    for q in range(o):
        per=int(round(P*fx));r=r+a*pn(s*per/P,c*fr+seed,n*fr+seed*1.7,per);fx*=2;fr*=2;a*=.5
    return r
ss=lambda a,b,x:np.clip((x-a)/(b-a),0,1)**2*(3-2*np.clip((x-a)/(b-a),0,1))
def surface(u0,u1,d,nx,nt=420,mode='head'):
    u=np.linspace(u0,u1,nx);t=np.linspace(0,2*np.pi,nt,endpoint=False);U,T=np.meshgrid(u,t,indexing='ij');C,S=np.cos(T),np.sin(T);s=(U-d)
    s=np.mod(s,P)
    wob=.17*fb(s*0+np.mod(d,P),C,S,.94,.9,2,11)+.10*fb(s,C,S,2.5,1.6,2,3)          # ragged front
    v=U+wob if mode=='head' else U*0-9
    fine=fb(s,C,S,5,4,3,7);cell=1-np.abs(fb(s,C,S,6.25,5.2,3,21))*2.3;streak=fb(s,C,S,2.5,9,3,81);grit=fb(s,C,S,11.25,9,3,31);seam=np.exp(-((T-1.0)/.05)**2)
    ash=ss(.10,.34,v);char=ss(-.42,-.16,v);toast=ss(-1.35,-.30,v+.10*fine)
    # relief
    r=1+.004*fine+.006*seam
    r=r+.022*np.exp(-((v+.16)/.08)**2)*(1+1.2*fine)                                    # paper lifts before it burns
    crack=np.clip(cell-.62,0,1)*2.6
    r=r*(1-ash)+ash*(.93+.050*fb(s,C,S,2.5,2.2,2,41)+.035*fine+.022*grit+.022*streak-.030*crack-.02*np.clip(np.abs(np.mod(s*2.5+.5*fb(s,C,S,1.25,1.4,2,51),1)-.5)*8-3.4,0,1))
    r=r-char*(1-ash)*(.035+.03*fine)-.02*char*(1-ash)*crack
    # colour
    paper=.80+.035*np.sin(U*0+ (U-d)*2*np.pi*10/P*2)*.5+.02*fine-.05*seam
    burnt=paper*(1-toast*.72*(1+.3*fine))
    ac=np.clip(.34+.20*fb(s,C,S,2.5,2.2,2,41)+.20*fine+.24*grit+.22*streak-.20*crack,.035,.72)
    dark=.012+.02*np.clip(fine,0,1)
    col=burnt*(1-char)+dark*char;col=col*(1-ash)+ac*ash
    # ember: hot cells behind a broken film of ash
    band=np.exp(-((v-.03)/.105)**2)+.42*np.exp(-((v-.22)/.17)**2)*np.clip(crack*1.4+.25,0,1)
    film=np.clip(.36+1.15*fb(s,C,S,8.75,6.5,3,61)+.35*(crack-.3)+.25*streak,0,1)
    heat=np.clip(band*film*1.35,0,1)
    return u,U,T,r,np.clip(col,.008,.92),heat
def build(u,T,r,col,heat,mat,x0=0):
    nx,nt=r.shape;v=np.stack([u[:,None]+0*r+x0,-np.cos(T)*r,np.sin(T)*r],-1).reshape(-1,3)
    i=np.arange(nx-1)[:,None]*nt;j=np.arange(nt)[None];k=(j+1)%nt;f=np.stack([i+j,i+k,i+nt+k,i+nt+j],-1).reshape(-1,4)
    m=bpy.data.meshes.new('cig');m.vertices.add(len(v));m.vertices.foreach_set('co',v.astype('f').ravel());m.loops.add(f.size);m.loops.foreach_set('vertex_index',f.astype('i').ravel());m.polygons.add(len(f));m.polygons.foreach_set('loop_start',np.arange(0,f.size,4,dtype='i'));m.update(calc_edges=True)
    for n,a in(('col',col),('heat',heat)):m.attributes.new(n,'FLOAT','POINT').data.foreach_set('value',a.astype('f').ravel())
    m.materials.append(mat);m.shade_smooth();return link(bpy.data.objects.new('cig',m))
def material(glow):
    m=bpy.data.materials.new('cig');m.use_nodes=True;nt=m.node_tree;b=[n for n in nt.nodes if n.type=='BSDF_PRINCIPLED'][0];L=nt.links.new
    a=nt.nodes.new('ShaderNodeAttribute');a.attribute_name='col';L(a.outputs['Fac'],b.inputs['Base Color']);b.inputs['Roughness'].default_value=.85
    if glow:
        h=nt.nodes.new('ShaderNodeAttribute');h.attribute_name='heat';r=nt.nodes.new('ShaderNodeValToRGB');e=r.color_ramp;e.elements[0].color=(0,0,0,1);e.elements[1].color=(1,.40,.10,1)
        for p,c in((.22,(.10,.008,.0,1)),(.5,(.46,.055,.006,1)),(.78,(.86,.16,.022,1))):q=e.elements.new(p);q.color=c
        L(h.outputs['Fac'],r.inputs[0]);L(r.outputs[0],b.inputs['Emission Color']);b.inputs['Emission Strength'].default_value=1.7
    return m
def stage(w,h,sm,glow,scale):
    s=reset(w,h,sm);bg=[n for n in s.world.node_tree.nodes if n.type=='BACKGROUND'][0]
    if glow:bg.inputs[1].default_value=0
    else:
        bg.inputs[0].default_value=(.8,.8,.8,1);bg.inputs[1].default_value=.20
        area((-3,-7,9),(0,0,0),6,980);area((5,-6,-5),(0,0,0),3,40);area((3,5,6),(0,0,0),4,260)
    s.view_settings.view_transform='Standard';cam((0,-20,0),(0,0,0),ortho=scale);return s
W,H=414,228
if __name__=='__main__':
    job=sys.argv[1]
    if job=='head':
        fr=[int(a) for a in sys.argv[2].split('-')];sm=int(sys.argv[3])
        for glow in(0,1):
            stage(W,H,sm if not glow else max(16,sm//2),glow,W/PX);mat=material(glow);o=None
            for i in range(fr[0],fr[1]):
                u,U,T,r,c,h=surface(-1.62,3.0,-(-i)*P/N,560)
                if o:bpy.data.objects.remove(o)
                o=build(u,T,r,c,h if glow else h*0,mat,-.69);render('/home/claude/r/head/%s%02d.png'%('g' if glow else 'b',i))
    if job=='body':
        # paper strip and filter under the same light
        stage(1400,H,96,0,1400/PX);mat=material(0);u,U,T,r,c,h=surface(-7.8,7.8,0,1500,mode='paper');build(u,T,r,c,h*0,mat);render('/home/claude/r/head/paper.png')
        stage(330,H,128,0,330/PX);mat=material(0);u,U,T,r,c,h=surface(-1.84,1.84,0,600,mode='paper')
        C,S=np.cos(T),np.sin(T);sp=fb(np.mod(U,P),C,S,7.5,6,2,71);c=.36+.05*fb(np.mod(U,P),C,S,3.75,3,2,5)+np.where(sp>.34,.17,0);r=r*1.012
        edge=ss(1.50,1.52,U);ring=ss(1.36,1.38,U)*(1-ss(1.45,1.47,U));c=np.where(ring>.5,.045,c);c=c*(1-edge)+.80*edge;r=r-.012*edge
        e0=np.clip((U+1.84)/.07,0,1);r=r*(1-.10*(1-e0)**2);build(u,T,r,c,h*0,mat);render('/home/claude/r/head/filter.png')
