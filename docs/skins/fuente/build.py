import os
import sys
d=os.path.join(os.path.dirname(os.path.abspath(__file__)),sys.argv[1])
import os
S=os.path.join(os.path.dirname(os.path.abspath(__file__)),'compartido')+'/'
t=open(f'{d}/template.html').read(); a=open(f'{d}/app.js').read()
t=t.replace('/*{{AA_CSS}}*/',open(S+'aa.css').read()).replace('<!--{{AA_RAIL}}-->',open(S+'aa_rail.html').read())
a=a.replace('/*{{AA_JS}}*/',open(S+'aa.js').read())
open(f'{d}/index.html','w').write(t.replace('<script>/*APP*/</script>','<script>\n'+a+'\n</script>'))
