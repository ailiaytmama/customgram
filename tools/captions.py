"""Wraps every Russian caption of the app in tr("…"), so that people can replace it, and writes the full list to assets/words.txt. Safe to run again after each change."""
import re,glob,os
B='app/src/main/java/app/customgram/';CY=re.compile('[а-яёА-ЯЁ]');words=[]
def note(k):
    if k not in words:words.append(k)
def lit(s,i):
    """Parses the string literal at i, returns (end, parts) where parts are text or ('e',expr)."""
    if s.startswith('"""',i):j=s.index('"""',i+3)+3;return j,None
    j=i+1;parts=[];cur=''
    while s[j]!='"':
        if s[j]=='\\':cur+=s[j:j+2];j+=2;continue
        if s.startswith('${',j):
            k=j+2;d=1
            while d:
                if s[k]=='"':k=lit(s,k)[0];continue
                if s[k]=='{':d+=1
                if s[k]=='}':d-=1
                k+=1
            parts.append(cur);cur='';parts.append(('e',s[j+2:k-1]));j=k;continue
        m=re.match(r'\$([A-Za-z_]\w*)',s[j:j+60])
        if m:parts.append(cur);cur='';parts.append(('e',m.group(1)));j+=m.end();continue
        cur+=s[j];j+=1
    parts.append(cur);return j+1,parts
def walk(s,on=True):
    o='';i=0
    while i<len(s):
        c=s[i]
        # The camera report is for support and stays as it is.
        m=re.match(r'CamLog\.\w+\(',s[i:i+16])
        if m and on:
            j=i+m.end();d=1
            while d:
                if s[j]=='"':j=lit(s,j)[0];continue
                d+=(s[j]=='(')-(s[j]==')');j+=1
            o+=walk(s[i:j],False);i=j;continue
        if s.startswith('//',i) and not s[i-1:i]==':':
            j=s.find('\n',i);j=len(s) if j<0 else j;o+=s[i:j];i=j;continue
        if s.startswith('/*',i):j=s.index('*/',i)+2;o+=s[i:j];i=j;continue
        if c=="'":
            m=re.match(r"'(\\u\w{4}|\\.|[^\\])'",s[i:i+9])
            if m:o+=m.group(0);i+=m.end();continue
        if c!='"':o+=c;i+=1;continue
        j,p=lit(s,i)
        if p is None:o+=s[i:j];i=j;continue
        text=''.join(x for x in p if isinstance(x,str))
        if not on and CY.search(text) and re.search(r'\btr\($',o[-4:]):note(text)
        if not CY.search(text) or not on:
            o+='"'+''.join(x if isinstance(x,str) else '${'+walk(x[1],on)+'}' for x in p)+'"' if any(not isinstance(x,str) for x in p) else s[i:j];i=j
            if on is False and CY.search(text):pass
            continue
        done=re.search(r'\btr\($',o[-4:]);n=0;key='';args=[]
        for x in p:
            if isinstance(x,str):key+=x
            else:key+='{%d}'%n;n+=1;args.append(walk(x[1],on))
        note(key);o+='"'+key+'"' if done else 'tr("'+key+'"'+''.join(', '+a for a in args)+')';i=j
    return o
RAW=re.compile(r'^\s*(private )?enum class \w+\(val raw')
for f in sorted(glob.glob(B+'**/*.kt',recursive=True)):
    n=os.path.basename(f);s=open(f).read()
    if n in('Words.kt',):continue
    if n=='Eyes.kt':walk(s,False);continue
    out=[]
    # enum entries keep the original text and translate it on reading
    lines=s.split('\n');buf='';res=[]
    def flush():
        global buf
        if buf:res.append(walk(buf[:-1]));buf=''
    for l in lines:
        if RAW.match(l):
            flush();res.append(l)
            for m in re.finditer(r'\w+\("([^"]*)"',l.split('{',1)[1].split(';')[0]):
                if CY.search(m.group(1)):note(m.group(1))
        elif 'private val talk' in l or 'ChatUi(1, "Лёха"' in l:flush();res.append(l)
        else:buf+=l+'\n'
    flush();t='\n'.join(res)
    if t!=s:
        if 'package app.customgram.ui' not in t and 'import app.customgram.ui.tr' not in t:t=t.replace('\nimport ','\nimport app.customgram.ui.tr\nimport ',1) if '\nimport ' in t else t.replace('\n','\n\nimport app.customgram.ui.tr\n',1)
        open(f,'w').write(t);print('changed',n)
os.makedirs('app/src/main/assets',exist_ok=True);open('app/src/main/assets/words.txt','w').write('\n'.join(sorted(words,key=lambda x:(len(x)>40,x.lower())))+'\n')
print(len(words));pop=re.search(r'popular = listOf\((.*)\)',open(B+'ui/Words.kt').read()).group(1);print('not in list:',[x for x in re.findall(r'"([^"]*)"',pop) if x not in words])
