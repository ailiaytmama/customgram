import bpy,math,random
from mathutils import Vector,Matrix,noise
def reset(w,h,samples=64,transparent=True):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s=bpy.context.scene
    s.render.engine='CYCLES';s.cycles.device='CPU';s.cycles.samples=samples
    s.cycles.use_denoising=True
    try:s.cycles.denoiser='OPENIMAGEDENOISE'
    except Exception as e:print(e)
    s.cycles.max_bounces=8
    s.render.resolution_x=w;s.render.resolution_y=h;s.render.film_transparent=transparent
    s.view_settings.view_transform='AgX' if 'AgX' in [i.identifier for i in s.view_settings.bl_rna.properties['view_transform'].enum_items] or True else 'Filmic'
    s.render.image_settings.file_format='PNG';s.render.image_settings.color_mode='RGBA' if transparent else 'RGB'
    wd=bpy.data.worlds.new('w');s.world=wd;wd.use_nodes=True
    return s
def link(o):bpy.context.scene.collection.objects.link(o);return o
def mesh(name,v,f,mat=None,smooth=False):
    m=bpy.data.meshes.new(name);m.from_pydata(v,[],f);m.update()
    if mat:m.materials.append(mat)
    if smooth:m.shade_smooth()
    return link(bpy.data.objects.new(name,m))
def cam(loc,target,ortho=None,lens=35):
    c=bpy.data.cameras.new('c');o=link(bpy.data.objects.new('c',c));o.location=loc
    o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler()
    if ortho:c.type='ORTHO';c.ortho_scale=ortho
    else:c.lens=lens
    bpy.context.scene.camera=o;return o
def area(loc,target,size,e,sy=None,col=(1,1,1)):
    l=bpy.data.lights.new('a','AREA');l.energy=e;l.size=size;l.color=col
    if sy:l.shape='RECTANGLE';l.size_y=sy
    o=link(bpy.data.objects.new('a',l));o.location=loc
    o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler();return o
def pbr(name,col,rough=.5,metal=0,**k):
    m=bpy.data.materials.new(name);m.use_nodes=True;b=[n for n in m.node_tree.nodes if n.type=='BSDF_PRINCIPLED'][0]
    b.inputs['Base Color'].default_value=(*col,1);b.inputs['Roughness'].default_value=rough;b.inputs['Metallic'].default_value=metal
    for a,v in k.items():b.inputs[a.replace('_',' ')].default_value=v
    return m,b
def bump(m,b,scale,strength,dist=.02,detail=6):
    nt=m.node_tree;n=nt.nodes.new('ShaderNodeTexNoise');n.inputs['Scale'].default_value=scale;n.inputs['Detail'].default_value=detail
    tc=nt.nodes.new('ShaderNodeTexCoord');nt.links.new(tc.outputs['Object'],n.inputs['Vector'])
    u=nt.nodes.new('ShaderNodeBump');u.inputs['Strength'].default_value=strength;u.inputs['Distance'].default_value=dist
    nt.links.new(n.outputs[0],u.inputs['Height']);nt.links.new(u.outputs[0],b.inputs['Normal']);return n
def render(p):
    bpy.context.scene.render.filepath=p;bpy.ops.render.render(write_still=True)
