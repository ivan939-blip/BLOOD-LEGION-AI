"""Verify the deployed gateway without submitting a video."""
import json
import os
import re
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def main():
    address = os.environ["GATEWAY_URL"].strip().rstrip("/")
    url = urlsplit(address)
    hostname = url.hostname or ""
    if (
        url.scheme != "https"
        or url.netloc != hostname
        or url.path or url.query or url.fragment
        or not re.fullmatch(r"blood-legion-video-gateway\.[a-z0-9-]+\.workers\.dev", hostname)
    ):
        raise SystemExit("Unexpected deployment URL. No access code was sent.")

    opener = build_opener(NoRedirect())
    api = address + "/v1/limits"
    try:
        with opener.open(api, timeout=20):
            raise SystemExit("The gateway accepted an unauthenticated request.")
    except HTTPError as error:
        if error.code != 401:
            raise SystemExit(f"Unauthenticated check returned HTTP {error.code}.") from None

    request = Request(api, headers={"Authorization": "Bearer " + os.environ["BLOOD_LEGION_ACCESS_TOKEN"]})
    try:
        with opener.open(request, timeout=25) as response:
            data = json.load(response)
    except HTTPError as error:
        raise SystemExit(f"Authenticated balance check returned HTTP {error.code}.") from None

    credits = data.get("credits")
    if type(credits) is not int or credits < 0 or data.get("free_mode_available") is not True:
        raise SystemExit("Magic Hour did not confirm a usable free balance with auto reload disabled.")
    print(f"Protected gateway verified. Magic Hour balance: {credits} credits.")
    if summary := os.getenv("GITHUB_STEP_SUMMARY"):
        with open(summary, "a", encoding="utf-8") as file:
            file.write(f"Gateway: {address}\n\nVerified free-plan balance: {credits} credits.\n")


if __name__ == "__main__":
    main()
