"""Sends a course to Garmin Connect. Run by coach.garmin-courses, in the environment of the pinned garmin-mcp and with its login.

Commands as JSON on stdin, one a line, and as many answers on stdout; it ends with its input. These four are all it can do:

  {"command": "devices"}                                       the athlete's devices, and which was used last
  {"command": "create", "course": {...}}                       saves a course, made by coach.device-course
  {"command": "delete", "course_id": 1}                        deletes one
  {"command": "queue", "course_id": 1, "device_id": 2, "name": "..."}   the device gets it at its next sync

It is needed beside garmin-mcp's own `upload_course`, which loses the heights and can't queue a course for a device.
The addresses are those of Garmin Connect's own website, none of them documented.
"""

import contextlib
import functools
import json
import os
import sys

COURSES = "/course-service/course"


def devices(garmin, _):
    last = garmin.get_device_last_used() or {}
    return {
        "devices": [
            {"id": d.get("deviceId"), "name": d.get("productDisplayName") or d.get("displayName"),
             "courses": bool(d.get("courseCapable", True))}
            for d in garmin.get_devices() or []
        ],
        "last_used": last.get("userDeviceId"),
    }


def create(garmin, request):
    saved = garmin.client.post("connectapi", COURSES, json=request["course"], api=True) or {}
    return {"course_id": saved.get("courseId")}


def delete(garmin, request):
    try:
        garmin.client.delete("connectapi", f"{COURSES}/{int(request['course_id'])}")
    except Exception as e:
        if not str(e).startswith("API Error 404"):  # the athlete has deleted it already
            raise
    return {"deleted": True}


def queue(garmin, request):
    course, device = int(request["course_id"]), int(request["device_id"])
    message = {
        "deviceId": device,
        "messageUrl": f"course-service/course/fit/{course}/{device}?elevation=true",
        "messageType": "courses",
        "messageName": request["name"],
        "groupName": None,
        "priority": 1,
        "fileType": "FIT",
        "metaDataId": course,
    }
    response = garmin.client.post("connectapi", "device-service/devicemessage/messages", json=[message])
    status = getattr(response, "status_code", None)
    if status not in (None, 200, 201, 204):
        raise RuntimeError(f"HTTP {status}")
    return {"queued": True}


COMMANDS = {"devices": devices, "create": create, "delete": delete, "queue": queue}


def answer(request, login):
    command = COMMANDS.get(request.get("command"))
    if command is None:
        return {"error": f"Refusing: {request.get('command')}"}
    try:
        garmin = login()  # once: see saved_login
    except Exception as e:  # the app tells a login that ran out from other failures by "login failed"
        return {"error": f"Garmin login failed: {e}"}
    try:
        return command(garmin, request)
    except Exception as e:
        return {"error": str(e) or type(e).__name__}


@functools.cache
def saved_login():
    from garmin_mcp import token_utils
    from garminconnect import Garmin

    garmin = Garmin(is_cn=os.getenv("GARMIN_IS_CN", "").lower() in ("1", "true", "yes"))
    garmin.login(token_utils.get_token_path())
    return garmin


if __name__ == "__main__":
    for line in sys.stdin:
        with contextlib.redirect_stdout(sys.stderr):  # the libraries may print
            result = answer(json.loads(line), saved_login)
        print(json.dumps(result), flush=True)
