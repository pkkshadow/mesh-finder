"""Embed the phone view only, excluding simulated readings and demo controls."""
from pathlib import Path

if '__file__' in globals():
    root = Path(__file__).resolve().parents[1]
else:
    Import('env')
    root = Path(env.subst('$PROJECT_DIR'))
    # Keep the local build account out of library log strings in distributed images.
    packages = Path(env.subst('$PROJECT_PACKAGES_DIR')).as_posix()
    env.Append(CCFLAGS=['-ffile-prefix-map=' + packages + '=/packages'])
page = (root / 'preview/index.html').read_text(encoding='utf-8')
page = page[:page.index('<section class=panel id=demo')] + page[page.index('<section class=panel>'):]
page = page[:page.index("if(location.protocol")] + "poll();\n</script></body></html>"
assert "SAMPLEONLY" not in page and ')MFWEB"' not in page
header = root / 'include/WebPage.h'
content = '#pragma once\nconstexpr char dashboard[] = R"MFWEB(' + page + ')MFWEB";\n'
if not header.exists() or header.read_text(encoding='utf-8') != content:
    header.write_text(content, encoding='utf-8')
