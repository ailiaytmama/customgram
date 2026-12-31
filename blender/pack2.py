import numpy as np,os
from PIL import Image,ImageFilter
D='/home/claude/r/';O='/home/claude/customgram/app/src/main/res/drawable-nodpi/'
def lv(a,lo,hi,g):return np.clip((a-lo)/(hi-lo),0,1)**g
def bw(im,k=1.0,g=1.0):
    a=np.asarray(im.convert('RGBA')).astype(float)/255;l=a[...,:3]@np.array([.3,.59,.11]);l=np.clip(l*k,0,1)**g;return Image.fromarray((np.dstack([l,l,l,a[...,3]])*255).astype('uint8'))
def atlas(ims,cols):
    w,h=ims[0].size;s=Image.new(ims[0].mode,(w*cols,h*(-(-len(ims)//cols))));[s.paste(i,((k%cols)*w,(k//cols)*h)) for k,i in enumerate(ims)];return s
sub=os.sys.argv[1]
if sub=='cig':
    b=[bw(Image.open(D+'head/b%02d.png'%i),1.18) for i in range(32)];a=atlas(b,4);a.save(O+'burn_base.webp',quality=86,method=6);print('base',a.size)
    g=[]
    for i in range(32):
        im=Image.open(D+'head/g%02d.png'%i).convert('RGB').crop((40,0,340,228));x=np.asarray(im).astype(float)
        gl=np.asarray(im.filter(ImageFilter.GaussianBlur(9))).astype(float)*.55+np.asarray(im.filter(ImageFilter.GaussianBlur(26))).astype(float)*.75
        y=np.clip(x*.92+gl,0,255);w=np.minimum(1,np.minimum(np.arange(300)/26,np.arange(300)[::-1]/50))[None,:,None];y*=w;g.append(Image.fromarray(y.astype('uint8')).resize((200,152),Image.LANCZOS))
    a=atlas(g,8);a.save(O+'burn_glow.webp',quality=88,method=6);print('glow',a.size)
    bw(Image.open(D+'head/paper.png'),1.18).save(O+'cig_paper.webp',quality=90,method=6);bw(Image.open(D+'head/filter.png'),1.18).save(O+'cig_filter.webp',quality=90,method=6)
    # ragged end of the ash column (alpha only)
    r=np.random.default_rng(4);h=228;w=96;y=np.linspace(-1.267,1.267,h);e=.62*np.sqrt(np.clip(1-(y/.98)**2,0,1))
    n=np.convolve(r.normal(size=h+40),np.hanning(13)/6,'same')[20:-20]*.11+np.convolve(r.normal(size=h+40),np.hanning(5)/2.5,'same')[20:-20]*.05
    edge=(e+n)*90/w;x=np.linspace(0,1,w)[None];m=np.clip((edge[:,None]-x)*w/2.2,0,1);sh=np.clip((edge[:,None]-x)*3.2,0,1)**.7
    Image.fromarray((np.dstack([sh*255]*3+[m*255])).astype('uint8')).save(O+'ash_tip.webp',lossless=True)
    s=Image.open(D+'smoke/atlas.png');s.save(O+'smoke.webp',quality=82,method=6);print('smoke',s.size)
    for f in('cig_ash.webp',):
        if os.path.exists(O+f):os.remove(O+f)
if sub=='fall':
    f=[bw(Image.open(D+'fall/f%02d.png'%i),1.18) for i in range(26)];a=atlas([i.resize((300,300),Image.LANCZOS) for i in f],7);a.save(O+'ash_fall.webp',quality=84,method=6);print('fall',a.size)
