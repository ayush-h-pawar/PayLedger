"""Run with Python 3 and a Java 21 JDK. Uses a disposable database."""
import tempfile,subprocess,shutil,time,urllib.request,urllib.error,json,http.cookiejar,os,pathlib
base=pathlib.Path(__file__).resolve().parent
def client():
    browser=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    def call(op,bad=False,**fields):
        req=urllib.request.Request('http://127.0.0.1:18927/api',json.dumps(dict(op=op,**fields)).encode(),{'X-PayLedger':'1'})
        try:
            result=json.load(browser.open(req))
            assert not bad,op
            return result
        except urllib.error.HTTPError as err:
            assert bad and err.code==400,err.read()
    return call
with tempfile.TemporaryDirectory() as tmp:
    for name in ['PayLedger.java','h2.jar','gson.jar']:shutil.copy(base/name,tmp)
    for roundno in range(2):
        proc=subprocess.Popen(['java','-cp',os.pathsep.join(['h2.jar','gson.jar']),'PayLedger.java'],cwd=tmp,env=dict(os.environ,PORT='18927',BIND='127.0.0.1',SECURE_COOKIE='false'),stdout=subprocess.PIPE)
        try:
            assert b'PayLedger http' in proc.stdout.readline()
            admin,member,other=client(),client(),client()
            credentials=dict(email='test@example.org',password='temporaryExample123')
            if roundno:
                state=admin('login',**credentials)
                assert len(state['journal'])==6
                assert {r['status'] for r in state['payments']}=={'Matched','Reversed'}
                admin('logout')
                assert not admin('state')
                continue
            admin('register',**credentials)
            code=admin('invite',note='Operator')['code']
            member('register',email='staff@example.org',password='temporaryExample123',code=code)
            for ref,amount in [('AAA','100000'),('BBB','50'),('CCC','60')]:
                pay=dict(ref=ref,amount=amount,src='Bank A',dst='Bank B')
                state=member('create',**pay)
                member('create',bad=True,**pay)
                if ref=='AAA':
                    assert not state['journal']
                    member('Approve',bad=True,ref=ref)
                    admin('Approve',ref=ref)
                admin('Fail' if ref=='CCC' else 'Confirm',ref=ref,amount='100000')
                admin('Reconcile',ref=ref)
                admin('Reconcile',ref=ref,bad=True)
                if ref!='AAA':
                    admin('Investigate',ref=ref)
                    admin('Resolve',ref=ref,note='Return reserve')
            assert not other('register',email='isolated@example.org',password='temporaryExample123')['payments']
            admin('toggle',note='staff@example.org')
            assert not member('state')
        finally:
            proc.terminate()
            proc.wait()
print('PASS: access, isolation, risk, duplicate handling, settlement, reversals, restart and logout')
