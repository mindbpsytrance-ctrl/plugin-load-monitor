"""make_manifest.py <source mod.json> <hooks.json> <out mod.json>: the finished manifest (docs/sdk/building.md)."""
import json, sys

src, hooks_path, out = sys.argv[1:4]
m = json.load(open(src))
h = json.load(open(hooks_path))
targets = dict(m.get("targets", {}))


def tid(t):
    for k, v in targets.items():
        if v == t:
            return k
    k = t["class"] if t["kind"] == "class" else t["owner"] + "." + t["name"]
    k = k.replace("/", ".").replace("$", "_").replace("<init>", "init")
    k = "".join(c for c in k if c.isalnum() or c in "_.-")
    base, n = k, 2
    while k in targets:
        k = f"{base}-{n}"
        n += 1
    targets[k] = t
    return k


hooks = list(m.get("hooks", []))
for x in h["hooks"]:
    e = {"id": x["id"], "target": tid(x["target"]), "transform": x["transform"]}
    if "method_from" in x:
        e["method"] = {"from_target": tid(x["method_from"])}
        e["body"] = {"template": x["body"]}
    if "match" in x:
        mt = x["match"]
        e["match"] = {"opcode": mt["opcode"]}
        if "target" in mt:
            e["match"]["target"] = tid(mt["target"])
        else:
            for k in ("owner", "name", "descriptor"):
                e["match"][k] = mt[k]
        e["match"]["occurrence"] = mt["occurrence"]
    e["bridge"] = x["bridge"]
    hooks.append(e)

new = {"manifest_version": m["manifest_version"], "mod": m["mod"], "built_against": m["built_against"]}
if h.get("hook_classes"):
    new["helper"] = {"jar": "helper.jar", "class": h["hook_classes"][0]}
new["targets"] = targets
new["hooks"] = hooks
if h.get("fields"):
    raise SystemExit("fields not handled")
if h.get("access"):
    new["opens"] = sorted({tid(a) for a in h["access"]})
for k, v in m.items():
    if k not in new:
        new[k] = v
json.dump(new, open(out, "w"), indent=2)
print("MANIFEST_OK", out)
