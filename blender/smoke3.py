"""A smoke sheet with depth: tracers at many depths ride one divergence-free flow that repeats every loop."""
import numpy as np
from scipy.ndimage import gaussian_filter
from PIL import Image
r=np.random.default_rng(12);W,H=192,448;L=72;A=190;S=2
M=[]
for i,(lam,om,a) in enumerate([(230,1,1.15),(150,-1,.95),(118,2,.85),(82,-2,.62),(64,3,.50),(46,-3,.34),(35,4,.22)]):
    th=r.uniform(.15,.95)*np.pi*(1 if i%2 else -1);M.append((2*np.pi/lam*np.cos(th),2*np.pi/lam*np.sin(th),2*np.pi*om/L,r.uniform(0,6.3),a*lam/(2*np.pi),r.uniform(.5,1.5)*(1 if i%2 else -1)))
def vel(x,y,w,t):
    h=np.clip((y-14)/210,0,1)**1.15;u=0*x;v=0*x
    for kx,ky,om,p,a,sw in M:
        c=np.cos(kx*x+ky*y-om*t+p+w*sw*(.35+2.3*h));u+=a*ky*c;v-=a*kx*c
    return u*h*2.7,2.75-.5*h+v*h*1.25
nw,nu=90,46;w0,u0=np.meshgrid(np.linspace(-1,1,nw),np.linspace(-1,1,nu));w0,u0=w0.ravel(),u0.ravel();n=len(w0)
px=py=pw=wt=ag=np.zeros(0);out=[]
for f in range(A+L):
    t=float(f);j=r.normal(0,.35,n);px=np.r_[px,96+u0*.9+w0*.7+.8*np.sin(2*np.pi*f/L)+j];py=np.r_[py,r.uniform(0,2.8,n)];pw=np.r_[pw,w0+r.normal(0,.01,n)];ag=np.r_[ag,np.zeros(n)]
    wt=np.r_[wt,np.sqrt(np.clip(1-w0**2,0.05,1))*(.86+.14*np.sin(2*np.pi*2*f/L))]
    a,b=vel(px,py,pw,t);c,d=vel(px+a*.5,py+b*.5,pw,t+.5);px=px+c;py=py+d;ag+=1
    k=(py<H+4)&(ag<A);px,py,pw,wt,ag=px[k],py[k],pw[k],wt[k],ag[k]
    if f>=A:
        h=np.histogram2d(py*S,px*S,bins=(H*S,W*S),range=((0,H*S),(0,W*S)),weights=wt*np.exp(-ag/115))[0];out.append(gaussian_filter(h,1.05))
print(len(px));y=np.linspace(0,1,H*S)[:,None];x=np.linspace(-1,1,W*S)[None];T=[]
for q in out:
    soft=gaussian_filter(q,(9,7));d=q*.62+soft*.62;a=1-np.exp(-d*.17);a*=np.clip(y*30,0,1)*np.clip((1-y)*1.9,0,1)**1.2*np.clip((1-np.abs(x))*5,0,1)*.82
    T.append(Image.fromarray((np.clip(a[::-1],0,1)*255).astype('uint8')).resize((W,H),Image.LANCZOS))
at=Image.new('L',(W*18,H*4));[at.paste(t,((i%18)*W,(i//18)*H)) for i,t in enumerate(T)];at.save('smoke/atlas.png');print(at.size)
s=Image.new('L',(6*200,448));[s.paste(T[i*12],(i*200,0)) for i in range(6)];s.save('/tmp/h.png')
