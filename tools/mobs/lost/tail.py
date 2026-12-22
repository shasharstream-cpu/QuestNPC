buf = io.BytesIO(); tex.save(buf, "PNG")
root_groups = [g for g, p in groups.values() if p is None]
clean = [{k: v for k, v in e.items() if not k.startswith("_")} for e in elements]
bb = {"meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
      "name": "lost_one", "model_identifier": "lost_one", "visible_box": [2, 3, 1],
      "variable_placeholders": "", "variable_placeholder_buttons": [], "timeline_setups": [], "unhandled_root_fields": {},
      "resolution": {"width": 128, "height": 128}, "elements": clean, "outliner": root_groups,
      "textures": [{"path": "", "name": "lost_one.png", "folder": "", "namespace": "", "id": "0", "width": 128, "height": 128,
                    "uv_width": 128, "uv_height": 128, "particle": False, "use_as_default": False, "layers_enabled": False,
                    "sync_to_project": "", "render_mode": "default", "render_sides": "auto", "frame_time": 1, "frame_order_type": "loop",
                    "frame_order": "", "frame_interpolate": False, "visible": True, "internal": True, "saved": False, "uuid": U(),
                    "relative_path": "", "source": "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()}],
      "animations": []}
json.dump(bb, open(sys.argv[1] + "/lost_one.bbmodel", "w"), ensure_ascii=False, indent=1)
tex.save(sys.argv[1] + "/lost_one.png")
print(len(elements), "cubes")
