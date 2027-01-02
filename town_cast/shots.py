import sys; sys.path.insert(0,sys.argv[1]+"/bounce/tools"); import thumb
P={"arms.raise":(3,3),"arms.swing":(14,14),"arms.twist":(30,30),"head.nod":7,"head.tilt":-5,"torso.pitch":-3}
thumb.CHARS={"ali":dict(avatar="ali",face="aura",pose=P,yaw=-14),
 "glow":dict(avatar="ali",face="aura_glow",pose={"rarm.swing":92,"rarm.raise":0,"head.nod":10},yaw=-24),
 "shadow":dict(avatar="ali_shadow",face="aura_glow",pose={"arms.raise":(28,28),"head.nod":8},yaw=10)}
sys.argv=["thumb","render","--only","ali","--res","1500","--samples","24"]; thumb.main()
