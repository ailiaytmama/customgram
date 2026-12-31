"""Wear overlays for Customgram: neutral grey = no change, lighter and darker marks work through the Overlay blend."""
import numpy as np
from scipy.ndimage import gaussian_filter,map_coordinates,distance_transform_edt
from PIL import Image,ImageDraw
W,H=540,1100;O='/home/claude/customgram/app/src/main/res/drawable-nodpi/';r=np.random.default_rng(8)
def fbm(s,oct=6,seed=0,p=.55):
    q=np.random.default_rng(seed);o=np.zeros((H,W));a=1;t=0
    for k in range(oct):
        n=q.normal(size=(H,W));g=gaussian_filter(n,s,mode='wrap');o+=a*g/g.std();t+=a;a*=p;s=max(.6,s/2)
    return o/t
def save(n,a):
    a=np.clip(a,-1,1);Image.fromarray(((a*.5+.5)*255).astype('uint8')).save(O+f'wear_{n}.webp',quality=82,method=6);return a
def lines(n,lw,curve,seed,lenr=(80,700),bias=None):
    q=np.random.default_rng(seed);im=Image.new('L',(W*2,H*2));d=ImageDraw.Draw(im)
    for _ in range(n):
        x,y=q.uniform(0,W*2),q.uniform(0,H*2);a=q.normal(bias,.25) if bias is not None else q.uniform(0,np.pi);l=q.uniform(*lenr);pts=[];c=q.normal(0,curve)
        for t in np.linspace(0,1,24):pts.append((x+np.cos(a+c*t)*l*t,y+np.sin(a+c*t)*l*t))
        d.line(pts,fill=int(q.uniform(60,255)),width=int(q.integers(*lw)))
    return np.asarray(im.resize((W,H),Image.LANCZOS)).astype(float)/255
yy,xx=np.mgrid[0:H,0:W];edge=np.minimum(np.minimum(xx,W-1-xx),np.minimum(yy,H-1-yy))/W
T={}
m=lines(260,(1,3),.25,1)*(.4+.6*(fbm(60,4,2)>.1));T['scratch']=save('scratch',m*.95-lines(90,(1,2),.2,3)*.6)
g=fbm(34,7,4);w=np.clip((g*.42+.58-edge*4.2)*1.5,0,1);T['worn']=save('worn',w*(.55+.45*np.clip(fbm(3,3,5),0,1))-.25*np.clip(fbm(90,3,6),0,1)*w)
d=np.zeros((H,W));k=r.integers(0,H*W,5200);d.flat[k]=r.uniform(.4,1,5200)**2;big=np.zeros((H,W));k=r.integers(0,H*W,240);big.flat[k]=1;T['dust']=save('dust',np.clip(d*.9+gaussian_filter(big,1.1)*7*.8+lines(46,(1,2),1.6,7,(12,70))*.8,0,1))
# crumpled paper: random facets lit from one side
from scipy.interpolate import LinearNDInterpolator
def facets(n,amp,seed):
    q=np.random.default_rng(seed);P=np.concatenate([np.stack([q.uniform(-80,W+80,n),q.uniform(-80,H+80,n)],1),[[-300,-300],[W+300,-300],[-300,H+300],[W+300,H+300]]]);return LinearNDInterpolator(P,q.normal(0,amp,len(P)))(xx,yy)
s=facets(90,34,21)+facets(420,9,22)+facets(1500,2.4,23)+5*fbm(30,3,9);s=gaussian_filter(s,.9);gy,gx=np.gradient(s);L=gx*.55+gy*.83;T['crumple']=save('crumple',np.tanh(L*.62)*.72+fbm(2,2,10)*.03)
f=np.zeros((H,W))
for v in(W/2,):f+=np.exp(-((xx-v-3*fbm(80,2,11))/1.5)**2)*.9-np.exp(-((xx-v-4)/5)**2)*.35
for v in(H/3,2*H/3):f+=np.exp(-((yy-v-3*fbm(80,2,12))/1.5)**2)*.9-np.exp(-((yy-v-4)/5)**2)*.35
T['fold']=save('fold',f*(.65+.35*(fbm(12,3,13)>-.3))+.14*np.sign(np.sin(xx/W*2*np.pi))*np.sign(np.sin(yy/H*3*np.pi))*0+.10*((xx<W/2)*1.-.5))
z=np.abs(fbm(46,6,14,.62));z2=np.abs(fbm(20,5,15,.6));c=np.exp(-(z/.018)**2)*(fbm(70,3,16)>-.2)+.6*np.exp(-(z2/.016)**2)*(fbm(50,3,17)>.5);c=np.clip(c,0,1);T['crack']=save('crack',-c*.95+np.roll(np.roll(c,1,0),1,1)*.45)
st=np.zeros((H,W))
for _ in range(6):
    px,py,R=r.uniform(40,W-40),r.uniform(60,H-60),r.uniform(48,130);q=np.hypot(xx-px,yy-py)+6*fbm(26,3,int(r.integers(99)));ring=np.exp(-((q-R)/2.6)**2)*(.55+.45*(fbm(30,2,int(r.integers(99)))>-.2));st+=ring*.75+(q<R)*.13+np.exp(-((q-R+7)/8)**2)*.12
T['stain']=save('stain',-np.clip(st+.18*np.clip(fbm(70,4,18),0,2),0,1)*.9)
fm=np.zeros((H,W))
for _ in range(34):
    x=r.uniform(0,W);fm+=np.exp(-((xx-x-1.5*np.sin(yy/r.uniform(60,300)+r.uniform(0,6)))/.7)**2)*r.uniform(.15,.9)*(np.sin(yy/H*np.pi*r.uniform(.5,3)+r.uniform(0,6))>-.2)
T['film']=save('film',np.clip(fm,0,1)*.9+r.normal(0,.12,(H,W))+gaussian_filter((r.random((H,W))>.99985)*1.,2.4)*14*.8)
T['dots']=save('dots',(.5*(np.sin((xx+yy)*2*np.pi/9)+np.sin((xx-yy)*2*np.pi/9)))*.5*(.5+.5*np.clip(fbm(90,2,19)+.6,0,1)))
def print_(cx,cy,sz,ang,seed):
    u=(xx-cx)*np.cos(ang)+(yy-cy)*np.sin(ang);v=-(xx-cx)*np.sin(ang)+(yy-cy)*np.cos(ang);q=np.hypot(u/.78,v+np.where(v>0,0,-.25*np.abs(u)));n=fbm(18,3,seed);m=np.clip((1-(np.hypot(u/.72,v)/sz))*5,0,1);return np.clip(np.sin(q*2*np.pi/6.2+n*2.3)*2,0,1)*m*(.45+.55*np.clip(fbm(9,3,seed+1)+.7,0,1))
T['prints']=save('prints',np.clip(sum(print_(*a) for a in[(120,240,62,.3,20),(410,520,66,-.5,22),(210,860,60,.9,24),(455,930,54,.1,26)]),0,1)*.75)
bh=np.zeros((H,W))
for _ in range(9):
    px,py,R=r.uniform(20,W-20),r.uniform(30,H-30),r.uniform(9,26);q=np.hypot(xx-px,yy-py)+4*fbm(8,3,int(r.integers(99)));bh-=np.clip((R-q)/2,0,1)*1.0+np.exp(-(np.clip(q-R,0,99)/9)**2)*.75*(q>=R)
T['burns']=save('burns',np.clip(bh,-1,0))
s=Image.new('L',(len(T)*150,300));[s.paste(Image.fromarray(((np.clip(a,-1,1)*.5+.5)*255).astype('uint8')).resize((147,300)),(i*150,0)) for i,a in enumerate(T.values())];s.save('/tmp/h.png');print(list(T))
