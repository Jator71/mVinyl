"""Sets a new Jellyfin up with the user demo/demo, the music in /music and two playlists: python jellyfin.py <address>"""
import json
import sys
import time
import urllib.error
import urllib.request

BASE = sys.argv[1]
headers = {"Content-Type": "application/json", "Authorization": 'MediaBrowser Client="setup", Device="setup", DeviceId="setup", Version="1"'}


def call(method: str, path: str, body=None):
    request = urllib.request.Request(BASE + path, method=method, data=None if body is None else json.dumps(body).encode(), headers=headers)
    with urllib.request.urlopen(request, timeout=60) as answer:
        text = answer.read()
    return json.loads(text) if text else None


def wait(what: str, ready):
    for _ in range(90):
        try:
            if value := ready():
                return value
        except (urllib.error.URLError, ConnectionError, TimeoutError):
            pass
        time.sleep(2)
    raise SystemExit(f"Gave up waiting for {what}.")


wait("Jellyfin", lambda: call("GET", "/Startup/User"))
call("POST", "/Startup/Configuration", {"UICulture": "en-US", "MetadataCountryCode": "US", "PreferredMetadataLanguage": "en"})
call("POST", "/Startup/User", {"Name": "demo", "Password": "demo"})
call("POST", "/Startup/Complete")
login = call("POST", "/Users/AuthenticateByName", {"Username": "demo", "Pw": "demo"})
headers["Authorization"] += f', Token="{login["AccessToken"]}"'
user = login["User"]["Id"]
call("POST", "/Library/VirtualFolders?name=Music&collectionType=music&paths=/music&refreshLibrary=true", {"LibraryOptions": {"PathInfos": [{"Path": "/music"}]}})
time.sleep(3)
songs = lambda: call("GET", f"/Items?userId={user}&recursive=true&includeItemTypes=Audio&sortBy=SortName")["Items"]
call("POST", "/Library/Refresh")  # sometimes adding the folder doesn't start it
found = wait("the songs", lambda: (now := songs()) and len(now) == 52 and now)
for name, part in (("Quiet nights", found[:5]), ("Road trip", found[20:28])):
    call("POST", "/Playlists", {"Name": name, "Ids": [song["Id"] for song in part], "UserId": user, "MediaType": "Audio"})
time.sleep(15)  # covers come after the songs
print(f"{len(found)} songs, token {login['AccessToken']}")
with open("jellyfin.token", "w") as file:
    file.write(login["AccessToken"])
