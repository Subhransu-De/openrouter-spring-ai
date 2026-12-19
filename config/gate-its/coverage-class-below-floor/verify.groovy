def log = new File(basedir, 'build.log').text
assert log.contains('Rule violated for class example.Untested') : 'JaCoCo did not fail on the per-class coverage floor'
assert !log.contains('Rule violated for bundle') : 'Bundle coverage also failed, so this project does not isolate the per-class floor'
