def log = new File(basedir, 'build.log').text
assert log.contains('Forbidden method invocation: java.lang.String#getBytes() [Uses default charset]') && log.contains('in example.EncodingCheck') : 'forbiddenapis did not report the default charset in test code'
assert log.contains('testCheck (forbidden-test-apis) on project gate-it-forbidden-test-api') : 'The forbidden-test-apis execution did not fail the build'
