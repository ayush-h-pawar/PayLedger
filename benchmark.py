"""Local hosted-mode regression and workload on disposable synthetic records."""
import concurrent.futures as futures, tempfile, shutil, pathlib, os, subprocess, secrets, json, http.client, time
base=pathlib.Path(__file__).resolve().parent
def call(op,cookie='',expect=200,**params):
    conn=http.client.HTTPConnection('127.0.0.1',18929,timeout=20)
    conn.request('POST','/api',json.dumps(dict(op=op,**params)),{'Cookie':cookie,'X-PayLedger':'1','Content-Type':'application/json'})
    res=conn.getresponse()
    data=json.loads(res.read())
    assert res.status==expect,(op,res.status,data.get('error'))
    assert res.getheader('X-Frame-Options')=='DENY'
    header=res.getheader('Set-Cookie','')
    if header: assert 'Secure' in header and 'HttpOnly' in header
    conn.close()
    return data,header.split(';')[0]
def run():
    cred=dict(email='owner@example.org',password=secrets.token_hex(12))
    call('register',expect=400,**cred)
    _,sid=call('register',code=secret,**cred)
    call('register',expect=400,code=secret,email='next@example.org',password=cred['password'])
    call('state',sid,400,note='a'*8200)
    call('create',sid,src='Desk',dst='Vendor',ref='Test',amount='120000')
    call('Approve',sid,400,ref='Test')
    invite=call('invite',sid,note='Reviewer')[0]['code']
    _,review=call('register',email='review@example.org',password=cred['password'],code=invite)
    call('Approve',review,ref='Test')
    print('Hosted controls passed. Setup, secure cookie flags, size limit, separate approval.')
    for op,count in [('create',100),('state',300)]:
        def sample(i):
            params={} if op=='state' else dict(src='Account'+str(i),dst='Vendor',ref='Transfer'+str(i),amount='12.50')
            start=time.perf_counter()
            data=call(op,sid,**params)[0]
            assert data['email']==cred['email']
            return 1000*(time.perf_counter()-start)
        start=time.perf_counter()
        with futures.ThreadPoolExecutor(8) as pool: times=sorted(pool.map(sample,range(count)))
        duration=time.perf_counter()-start
        assert len(call('state',sid)[0]['payments'])==101
        print(f'{op}: {count} successful | {count/duration:.1f} req/s | median {times[count//2]:.1f} ms | p95 {times[int(count*.95)-1]:.1f} ms')
with tempfile.TemporaryDirectory() as folder:
    for f in ['PayLedger.java','gson.jar','h2.jar']:shutil.copy(base/f,folder)
    secret=secrets.token_hex(24)
    server=subprocess.Popen(['java','-cp',os.pathsep.join(['h2.jar','gson.jar']),'PayLedger.java'],cwd=folder,env=dict(os.environ,PORT='18929',SECURE_COOKIE='true',SETUP_CODE=secret,BIND='127.0.0.1'),stdout=subprocess.PIPE)
    try:
        assert b'PayLedger http' in server.stdout.readline()
        run()
    finally:
        server.terminate()
        server.wait()
