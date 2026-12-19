def log = new File(basedir, 'build.log').text
assert log.contains('Forbidden method invocation: java.lang.String#getBytes() [Uses default charset]') : 'forbiddenapis did not report the default charset'
assert log.contains('Forbidden field access: java.lang.System#out') : 'forbiddenapis did not report System.out in main code'
assert log.contains('Forbidden class/interface use: org.slf4j.LoggerFactory [Log through org.apache.commons.logging.LogFactory') : 'forbiddenapis did not ban SLF4J in main code'
assert log.contains('Forbidden method invocation: java.lang.reflect.AccessibleObject#setAccessible(boolean)') : 'forbiddenapis did not report reflective access in main code'
