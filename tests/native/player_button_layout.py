"""Native content must use Android's real text and image widgets.
Checks the layout resource consumed by the production button inflater.
"""
from pathlib import Path
import xml.etree.ElementTree as E
r=Path(__file__).resolve().parents[2]
p=r/'app/src/main/res/layout/player_button.xml'
assert p.is_file(),'Native player button layout is missing'
root=E.parse(p).getroot();a='{http://schemas.android.com/apk/res/android}'
assert root.tag=='merge'
content=list(root)[0]
assert content.tag=='LinearLayout' and content.attrib[a+'layout_gravity']=='center'
children={el.attrib.get(a+'id','').split('/')[-1]:el for el in content}
image=children['player_button_icon'];label=children['player_button_label']
assert image.tag=='ImageView','Icon must be drawn by the standard Android image widget'
assert label.tag=='TextView','Caption must be drawn by the standard Android text widget'
assert label.attrib[a+'textColor']=='#EFF2EA','Native text color must be explicit before drawing'
assert label.attrib[a+'includeFontPadding']=='false'
assert all(el.attrib.get(a+'focusable')=='false' for el in [content,image,label]),'Content must not steal remote focus from its button'
print('Native player content: centered ImageView/TextView layout with visible text and single focus target')
