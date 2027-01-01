"""Writes plan.json for "Ali's Shadow". python make_plan.py <clip dir>"""
import json, os, sys
BX, BY = -6.0, -4.6                                 # Ali's bench
SL = [-10.5, -5.6]                                  # the streetlight
LIE = dict(x=BX, y=BY, z=1.5, yaw=90)
ALI = [BX, BY + .9, 0]
GANG = ["dex", "ben", "theo", "kai", "jax", "principal", "mayor", "red"]
def sh(at, on, size, height, az, **k): return dict(at=at, on=on, size=size, height=height, az=az, world_az=True, **k)
def d(who, do, at=0, **k): return dict(who=who, do=do, at=at, **k)
bench = dict(prop="ali_bench", pos=[BX, BY + .1, 0])
light = dict(prop="streetlight", pos=SL + [0], yaw=0)
glow = lambda **k: dict(prop="street_glow", pos=SL + [0], yaw=0, **k)
pool = lambda x, y, keys: dict(prop="shadow_pool", name="pool", pos=[x, y, 0], path=[[t, x, y, 0, 0, 0, s] for t, s in keys])
birds = lambda **k: [dict(id="p%d" % i, style="pigeon", scale=.42, at=[x, y, r], pecks=[.3 + .2 * i, 1.0 + .25 * i, 1.9 + .2 * i], **k) for i, (x, y, r) in enumerate(((.2, -.6, 150), (2.2, .2, 200), (3.9, -.8, 120)))]
SIT = {"legs.swing": (86, 86), "legs.raise": (7, 7), "arms.swing": (36, 36), "arms.raise": (2, 2), "arms.twist": (38, 38), "torso.pitch": -6, "head.nod": 14, "head.tilt": 13}
def seated(who, face, **p): return [d(who, "sit", on="bench2", face=face, pre=1), d(who, "pose", pose=dict(SIT, **p), keep=True, pre=1), d(who, "face", 0, face=face)]
sleepy = seated("ali", "sleep")
B = []
def beat(text, **k): k.setdefault("set", "park"); k.setdefault("life", [0, 0]); B.append(dict(text=text, **k))

beat("In this town, nobody fights Ali. Because nobody gets past his shadow.", place={"ali": [BX, BY + .9, 0], "dex": [2.6, -.6, 100], "shadow": [BX + 1.9, -1.2, -60, 5.6]},
     do=sleepy + [d("dex", "face", 0, face="furious2"), d("dex", "run", 0, to=[-1.3, -1.0], stop=True),
         d("shadow", "face", 0, face="aura_glow"), d("shadow", "sink", "w3", to=0, dur=.16), d("dex", "pose", "w2", pose={"rarm.swing": 150, "larm.swing": 60}, keep=True), d("dex", "face", "w3+0.1", face="terror"),
         d("shadow", "pose", "w4-0.05", pose={"rarm.swing": 120, "larm.swing": -40, "torso.twist": 30, "torso.pitch": 12}, keep=True),
         d("dex", "yeet", "w4+0.12", dx=13, dy=-16, h=30, dur=1.1),
         d("shadow", "pose", "w6", pose="arms_crossed", keep=True), d("shadow", "turn", "w6", yaw=-12)],
     props=[pool(BX + 1.9, -1.2, ((0, .01), ("w2", .3), ("w3", 1.9), ("w6", 1.9)))], sfx=[["whoosh", "w3", .9], ["hit_soft", "w11", .7]],
     shots=[sh(0, "prop:hook", "medium", "chest", -10, move="push", amount=.15, kick="w4+0.12"), sh("w6", ["shadow", "ali"], "medium", "chest", 14, move="push", amount=.3), sh("w10", "shadow", "close", "chest", -14, move="push", amount=.3, punch="w11")])

B[-1]["frames"] = [dict(name="hook", pos=[-3.4, -2.6, 0], size=[7.5, 3, 7.5])]

beat("Ali sleeps on the same bench. Every day. Hands in his pockets.", place={"ali": ALI, "gran": [1.2, -3.6, 15]},
     do=sleepy + [d("gran", "face", 0, face="happy"), d("gran", "hold", 0, item="birdseed"), d("gran", "nod", "w6"), ],
     turkeys=birds(), life=[2, 0], shots=[sh(0, ["ali", "gran"], "group", "chest", 10, move="push", amount=.25), sh("w6", "ali", "medium", "chest", -18, move="push", amount=.3)])

beat("One kid stole his sandwich.", place={"ali": ALI, "milo": [BX + 3.0, -7.4, 12]},
     do=sleepy + [d("milo", "face", 0, face="grin"), d("milo", "hold", "w2", item="sandwich"), d("milo", "scurry", "w3+0.15", to=[9, -6.6], stop=False)],
     props=[dict(prop="sandwich", pos=[BX + 2.6, -4.5, 1.47], hide="w2")], sfx=[["ui_pop", "w2", .7]],
     shots=[sh(0, ["ali", "milo"], "group", "chest", -8, move="push", amount=.25)])

beat("The shadow took it back. And his shoes.", place={"milo": [1.6, .6, -48], "shadow": [5.0, .8, 42, 5.6]},
     do=[d("milo", "face", 0, face="happy"), d("milo", "hold", 0, item="sandwich", until="w2"), d("shadow", "face", 0, face="aura_glow"), d("shadow", "sink", .05, to=0, dur=.2),
         d("milo", "shock", "w1"), d("milo", "face", "w1", face="terror"), d("shadow", "hold", "w2", item="sandwich", until="w5"), d("shadow", "hold", "w6", item="shoes"), d("milo", "look", "w6", nod=32), d("milo", "hop", "w7"), d("milo", "face", "w6", face="cry")],
     props=[pool(5.0, .8, ((0, 1.2), (.2, 1.9), (3, 1.9)))], sfx=[["whoosh", .05, .8], ["ui_pop", "w2", .8], ["ui_pop", "w6", .9]],
     shots=[sh(0, ["milo", "shadow"], "group", "chest", -12, move="push", amount=.2), sh("w5", ["milo", "shadow"], "group", "ground", 14, move="push", amount=.25)])

beat("Then Bruno came. Biggest boss in town. He brought fifty guys.", look="dusk", place={"bruno": [19, .6, 90]}, scale={"bruno": 1.35},
     do=[d("bruno", "face", 0, face="evil2"), d("bruno", "walk", 0, to=[3.5, .6], stop=True), d("bruno", "pose", "w8", pose="arms_crossed", keep=True)],
     followers=[dict(leader="bruno", n=40, cols=5, gap=3.0, row=2.6, back=4.6, avatars=GANG, faces=["angry2", "furious2", "evil2"])],
     props=[light, glow()], sfx=[["hit_soft", "w1", 1.0], ["hit_soft", "w4", 1.0], ["hit_soft", "w7", .8]],
     shots=[sh(0, "bruno", "medium", "ground", 62, move="push", amount=.3, follow=True), sh("w6", "prop:mob", "wide", "high", 62, move="pull", amount=.3)],
     frames=[dict(name="mob", pos=[10, .6, 0], size=[13, 11, 5])])

mob = lambda **k: [dict(leader="bruno", n=40, cols=8, gap=3.0, row=2.6, back=3.6, avatars=GANG, faces=["angry2", "furious2", "evil2"], **k)]
beat("\"Wake up, Ali!\" Ali didn't move.", look="dusk", place={"ali": ALI, "bruno": [BX + .5, 1.8, 176]}, scale={"bruno": 1.35},
     do=sleepy + [d("bruno", "face", 0, face="furious2"), d("bruno", "pose", 0, pose={"arms.swing": (150, 150), "arms.raise": (-30, -30), "torso.pitch": 14}), d("bruno", "face", "w2", face="angry2"), d("bruno", "hide", "w3-0.02")],
     followers=mob(), props=[light, glow()], sfx=[["hit_soft", 0, 1.0]],
     shots=[sh(0, "bruno", "close", "ground", 178, move="push", amount=.35), sh("w3", "ali", "medium", "chest", 14, move="push", amount=.25)])

beat("Grandma packed up her birdseed. \"Oh, you poor boys.\"", look="dusk", place={"gran": [3.4, -3.6, 15]},
     do=[d("gran", "face", 0, face="neutral"), d("gran", "hold", 0, item="birdseed", arm="down"), d("gran", "pose", pose={"rarm.swing": 42, "rarm.raise": 12}, keep=True, pre=1), d("gran", "nod", "w1"), d("gran", "face", "w5", face="sad"), d("gran", "look", "w5", turn=24, tilt=8), d("gran", "look", "w7", turn=-24)],
     turkeys=birds(), props=[light, glow()], sfx=[["cloth", "w1", .9]], shots=[sh(0, "gran", "medium", "chest", 24, move="push", amount=.25), sh("w5", "gran", "close", "chest", -8, move="push", amount=.25)])

beat("The streetlight flickered. Ali's shadow... stood up.", look="dusk", place={"ali": ALI, "shadow": [BX + .4, -.8, 0, 5.8]},
     do=sleepy + [d("shadow", "face", 0, face="aura_glow"), d("shadow", "sink", "w4", to=0, dur=.75), d("shadow", "pose", "w5+0.1", pose={"arms.raise": (30, 30), "head.nod": 10}, keep=True)],
     props=[light, glow(hide="w1+0.15"), glow(show="w1+0.3", hide="w2+0.1"), glow(show="w2+0.2", hide="w2+0.35"), glow(show="w5")] + [pool(BX, -.6, ((0, .01), ("w3", .05), ("w4", 2.2), (4, 2.2)))],
     dim=[["w1+0.15", .45], ["w1+0.3", 1], ["w2+0.1", .4], ["w2+0.45", .62]], sfx=[["ui_glitch", "w1+0.15", 1.0], ["ui_glitch", "w2+0.1", 1.0], ["whoosh", "w4", .9], ["hit_soft", "w5", 1.0]],
     shots=[sh(0, "prop:streetlight", "medium", "ground", 30, move="push", amount=.15), sh("w3", "prop:rise", "medium", "ground", -14, move="push", amount=.15, punch="w5")], frames=[dict(name="rise", pos=[BX, -2.0, 0], size=[7.5, 4, 8.5])])

beat("Ten guys. Gone! Twenty. Gone! Bruno's hat? Still in the air.", look="dusk", place={"bruno": [6.5, .6, 90], "bald": [6.5, .6, 20], "shadow": [-7, 1.6, -90]}, cast_over=1, scale={"bruno": 1.35, "bald": 1.35}, contacts=[["bruno", "bald", 0, 9]],
     do=[d("bruno", "face", 0, face="angry2"), d("bruno", "hide", "w5"), d("bald", "show", "w5"), d("bald", "face", 0, face="terror"), d("bald", "look", "w6+0.3", nod=-28), d("shadow", "face", 0, face="aura_glow"), d("shadow", "run", 0, to=[2.2, 3.4], stop=True), d("shadow", "whirl", "w2-0.1", until="w5+0.5", rate=1080), d("shadow", "pose", "w2-0.1", pose={"arms.raise": (88, 88)}, keep=True),
         d("bruno", "face", "w2", face="shock"), d("shadow", "pose", "w6", pose="arms_crossed", keep=True)],
     followers=[dict(leader="bruno", n=40, cols=5, gap=3.0, row=2.5, back=4.4, avatars=GANG, faces=["angry2", "furious2"], yeet=[dict(at="w2", n=12), dict(at="w5", n=28, step=.018)])],
     props=[light, glow(), dict(prop="bruno_cap", name="hat", pos=[6.5, .6, 7.4], path=[["w5", 6.5, .6, 0, 7.2, 0, 1.15], ["w6", 6.5, .7, 400, 10.4, 20, 1.15], ["w8", 6.5, .7, 900, 9.8, -14, 1.15], ["w11", 6.5, .7, 1500, 9.3, 12, 1.15], [4.6, 6.5, .7, 1620, 9.2, 0, 1.15]])],
     sfx=[["whoosh", 0, .8], ["punch", "w2", 1.1], ["whoosh", "w2+0.1", 1.0], ["bodyfall", "w2+0.3", .9], ["punch", "w5", 1.1], ["whoosh", "w5+0.1", 1.0], ["bodyfall", "w5+0.3", .9], ["boing", "w8", .9]],
     shots=[sh(0, "prop:fight", "medium", "chest", 24, move="push", amount=.2, kick="w2"), sh("w3", "prop:mob2", "medium", "chest", 34, move="pull", amount=.25, kick="w5"), sh("w6", "prop:hatshot", "medium", "chest", 12, move="push", amount=.15)],
     frames=[dict(name="fight", pos=[6.5, 1.0, 0], size=[14, 8, 9]), dict(name="mob2", pos=[11, .6, 0], size=[12, 9, 13]), dict(name="hatshot", pos=[6.5, .6, 0], size=[4, 3, 11.5])])

beat("Bruno ran. But his own shadow stayed. And bowed.", look="dusk", place={"bald": [1.0, 1.2, -20], "bshadow": [1.0, 1.2, 50, 9], "shadow": [-4.6, .4, -84]}, scale={"bald": 1.35, "bshadow": 1.35},
     do=[d("bald", "face", 0, face="scream"), d("bald", "pose", 0, pose="both_arms_up", keep=True), d("bald", "run", .32, to=[24, 2.2], stop=False), d("shadow", "face", 0, face="aura_glow"), d("shadow", "pose", 0, pose="arms_crossed", keep=True), d("bshadow", "face", 0, face="glow_sleep"),
         d("bshadow", "sink", "w2", to=0, dur=.4), d("bshadow", "pose", "w8-0.1", pose={"torso.pitch": 62, "head.nod": 18, "rarm.swing": 75, "rarm.twist": 55, "larm.swing": -35}, keep=True), d("shadow", "nod", "w8+0.3")],
     props=[light, glow(), pool(1.0, 1.2, ((0, 2.2), (5, 2.2)))], contacts=[["bald", "bshadow", "w0", "w4"]], sfx=[["whoosh", 0, .9], ["ui_pop", "w2", .7], ["boing", "w8", .7]],
     shots=[sh(0, ["bald", "shadow"], "group", "chest", 10, move="push", amount=.25), sh("w4", ["bshadow", "shadow"], "group", "chest", -12, move="push", amount=.25)])

beat("Ali opened one eye. \"Done?\"", look="dusk", place={"ali": ALI}, do=sleepy + [d("ali", "face", "w1+0.1", face="one_eye")], props=[light, glow()], sfx=[["ui_pop", "w1+0.1", .9]],
     shots=[sh(0, "ali", "close", "chest", 8, move="push", amount=.45, punch="w4")])

SX, SY = -4.4, 5.6
beat("The shadow nodded. It was so tired, it fell asleep on the grass.", look="dusk", place={"shadow": [SX, SY, 0]},
     do=[d("shadow", "face", 0, face="aura_glow"), d("shadow", "nod", "w2"), d("shadow", "face", "w5", face="glow_sleep"), d("shadow", "pose", "w3", pose={"torso.pitch": 20, "head.nod": 26, "arms.swing": (18, 18)}, keep=True), d("shadow", "fall_back", "w8")],
     props=[light, glow(), dict(prop="zzz", pos=[SX + .6, SY - 4.5, 2.6], show="w9", path=[["w9", SX + .6, SY - 4.5, 18, 1.8, 0, .7], [3.6, SX + .2, SY - 4.5, 18, 3.4, 0, 1.15]])], sfx=[["ui_question", "w2", .5], ["hit_soft", "w9", .8]], shots=[sh(0, "shadow", "medium", "chest", 12, move="push", amount=.3), sh("w6", "prop:napspot", "medium", "high", -18, move="push", amount=.15)], frames=[dict(name="napspot", pos=[SX, SY - 1.6, 0], size=[6.5, 7, 4.5])])

nap = d("shadow", "lie", pre=1, x=SX, y=SY, z=0, yaw=90, face="glow_sleep")
beat("So Ali took off his hoodie, and tucked it in. \"Good job, buddy.\"", look="dusk", place={"ali": [SX - .2, 2.9, 0], "tee": [SX - .2, 2.9, 0], "shadow": [SX, SY, 90]},
     do=[nap, d("ali", "face", 0, face="aura"), d("ali", "pose", "w2", pose={"arms.swing": (165, 165), "arms.raise": (-10, -10)}, keep=True), d("ali", "hide", "w5"), d("tee", "show", "w5"), d("tee", "face", 0, face="aura"),
         d("tee", "pose", "w5", pose={"arms.swing": (150, 150)}, keep=True), d("tee", "pose", "w7", pose={"torso.pitch": 24, "arms.swing": (70, 70), "head.nod": 12}, keep=True), d("tee", "pose", "w10", pose={"torso.pitch": 6, "head.nod": -8, "arms.swing": (30, 30)}, keep=True), d("tee", "face", "w10", face="happy")],
     contacts=[["ali", "tee", 0, 9], ["tee", "shadow", 0, 9], ["ali", "shadow", 0, 9]],
     props=[light, glow(), dict(prop="hoodie_blanket", name="hoodie", pos=[SX, SY, 0], yaw=90, show="w5", path=[["w5", SX, 4.0, 90, 5.6, 0, .9], ["w7", SX, SY, 90, 1.2, 0, 1.0], ["w8", SX, SY, 90, 1.0, 0, 1.0]])],
     sfx=[["cloth", "w2", 1.0], ["cloth", "w7", 1.0], ["sparkle", "w10", .5]], shots=[sh(0, ["ali", "shadow"], "medium", "chest", 28, move="push", amount=.25), sh("w6", ["tee", "shadow"], "group", "high", 14, move="push", amount=.3)])

beat("Then the bench went dark. Ali looked up.", look="dusk", place={"tee": [BX, BY + .9, 0]}, do=seated("tee", "aura", **{"head.nod": 0, "head.tilt": 0}) + [d("tee", "face", "w3", face="shock"), d("tee", "look", "w5", nod=-34)],
     props=[light, glow(hide="w3")], dim=[["w2", .5], ["w3", .14]], sfx=[["hit_soft", "w3", 1.2], ["fall", "w4", .6]], shots=[sh(0, "tee", "medium", "chest", 14, move="push", amount=.2), sh("w5", "tee", "close", "high", -10, move="push", amount=.35)])

beat("Grandma's shadow was ten stories tall.", look="dusk", place={"gran": [3.4, -2.0, 10], "giant": [3.4, -46, 0], "tee": [BX, -1.6, -100]}, scale={"giant": 9.0},
     do=[d("gran", "face", 0, face="happy"), d("gran", "hold", 0, item="birdseed"), d("giant", "face", 0, face="aura_glow"), d("giant", "pose", 0, pose={"arms.raise": (34, 34), "head.nod": 14}, keep=True), d("tee", "face", 0, face="shock"), d("tee", "look", 0, nod=-30)],
     props=[light], dim=[[0, .5]], sfx=[["hit_soft", 0, 1.15], ["rise", .1, .6]], frames=[dict(name="tall", pos=[1.0, -3, 0], size=[10, 3, 15.5])], shots=[sh(0, "prop:tall", "medium", "ground", 4, move="pull", amount=.45)])

beat("She smiled. \"Mine doesn't sleep.\"", look="dusk", place={"gran": [3.4, -2.0, 0], "giant": [3.4, -46, 0]}, scale={"giant": 9.0},
     do=[d("gran", "face", 0, face="happy"), d("gran", "face", "w2", face="smug"), d("gran", "hold", 0, item="birdseed"), d("gran", "nod", "w2"), d("giant", "face", 0, face="aura_glow"), d("giant", "pose", 0, pose={"arms.raise": (60, 60), "head.nod": 20}, keep=True)],
     props=[light], dim=[[0, .5], ["w3", .3]], sfx=[["hit_soft", "w4", 1.3]], shots=[sh(0, "gran", "medium", "ground", 0, move="push", amount=.3, punch="w4")])

NOT = {1: {"hands": "his own hands in his pockets, nobody gives anything"}, 11: {"asleep": "fall_back + sleeping glow face"}, 15: {"sleep": "she says hers does NOT sleep"}}
cast = dict(ali="ali", tee="ali_tee", shadow="ali_shadow", dex="dex", milo="milo", gran="grandma", giant="gran_shadow", bruno="pizza_guy", bald="bruno_nohat", bshadow="bruno_shadow")
for b in B:
    b["props"] = [bench] + b.get("props", [])
    b.pop("cast_over", None)
    if NOT.get(B.index(b)): b["not_shown"] = NOT[B.index(b)]
json.dump(dict(cast=cast, belly=False, beats=B), open(os.path.join(sys.argv[1], "plan.json"), "w"), indent=1)
print(len(B), "beats")
