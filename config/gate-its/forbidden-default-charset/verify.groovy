def log = new File(basedir, 'build.log').text
assert log.contains('Forbidden method invocation: java.lang.String#getBytes() [Uses default charset]') : 'forbiddenapis did not report the default charset'
assert log.contains('Forbidden field access: java.lang.System#out') : 'forbiddenapis did not report System.out in main code'
