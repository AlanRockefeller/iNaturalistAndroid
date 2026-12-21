"""Generate ignored, CI-only resources for the public PKCE client."""
import os
import re
from pathlib import Path
import xml.etree.ElementTree as ET

app = Path("iNaturalist")
key = os.environ.get("GOOGLE_MAPS_ANDROID_API_KEY", "")
if key and not re.fullmatch(r"AIza[A-Za-z0-9_-]{35}", key):
    raise SystemExit("Invalid Android Maps key format")
values = {
    "oauth_client_id": "ezbtYRgu46fMP_pdYfgYhFOIdAKhrqqjLnUs2O_nfes",
    "oauth_client_secret": "",
    "gmaps2_api_key": key or "disabled",  # Maps fragments require nonempty manifest metadata.
    "jwt_anonymous_api_secret": "",
    "facebook_app_id": "",
    "facebook_client_token": "",
    "amplitude_api_key": "",
    "inat_support_email_address": "support@inaturalist.org",
    "inat_help_url": "https://help.inaturalist.org/",
    "inat_network_info_url": "https://www.inaturalist.org/sites/affiliation",
}
resources = ET.Element("resources")
for name, value in values.items():
    ET.SubElement(resources, "string", name=name, translatable="false").text = value

# Refuse to overwrite a developer's local files.
with (app / "src/main/res/values/config.xml").open("xb") as stream:
    ET.ElementTree(resources).write(stream, encoding="utf-8", xml_declaration=True)
stub = (app / "google-services.example.json").read_text()
with (app / "google-services.json").open("x") as stream:
    stream.write(stub.replace('"org.inaturalist.android"', '"org.inaturalist.android.idtest"'))
