"""Writes updatePlugins.xml for a built plugin zip (REC-101 B, Ayan 3 Dec 2026).

IntelliJ IDEA reads this file from a custom plugin repository URL and offers the plugin's newer versions as updates.
Format: https://plugins.jetbrains.com/docs/intellij/custom-plugin-repository.html (id, version and idea-version must
match the plugin's plugin.xml, the url must be https). Everything is read from the plugin.xml inside the built zip,
so the file always matches what is installed; the change notes (from CHANGELOG.md) show in IntelliJ's update offer.

Usage: python update_plugins_xml.py <plugin zip> <download url of that zip> <output file>
"""
import io
import sys
import zipfile
import xml.etree.ElementTree as ET
from xml.sax.saxutils import escape, quoteattr


def plugin_xml(zip_path):
    """The text of META-INF/plugin.xml from the plugin's own jar in the zip (lib/*.jar)."""
    with zipfile.ZipFile(zip_path) as outer:
        for name in outer.namelist():
            if "/lib/" in name and name.endswith(".jar"):
                with zipfile.ZipFile(io.BytesIO(outer.read(name))) as jar:
                    if "META-INF/plugin.xml" in jar.namelist():
                        return jar.read("META-INF/plugin.xml").decode("utf-8")
    raise SystemExit("No jar with META-INF/plugin.xml in " + zip_path)


def cdata(text):
    return "<![CDATA[" + text.replace("]]>", "]]]]><![CDATA[>") + "]]>"


def main(zip_path, url, out_path):
    if not url.startswith("https://"):
        raise SystemExit("The download url must use https: " + url)
    root = ET.fromstring(plugin_xml(zip_path))
    plugin_id = root.findtext("id")
    version = root.findtext("version")
    if not plugin_id or not version:
        raise SystemExit("plugin.xml has no id or version")
    idea = root.find("idea-version")
    since = idea.get("since-build") if idea is not None else None
    until = idea.get("until-build") if idea is not None else None
    lines = ['<?xml version="1.0" encoding="UTF-8"?>', "<plugins>",
             "  <plugin id=" + quoteattr(plugin_id) + " url=" + quoteattr(url) + " version=" + quoteattr(version) + ">",
             "    <idea-version" + (" since-build=" + quoteattr(since) if since else "")
             + (" until-build=" + quoteattr(until) if until else "") + "/>"]
    name = root.findtext("name")
    if name:
        lines.append("    <name>" + escape(name) + "</name>")
    description = root.findtext("description")
    if description:
        lines.append("    <description>" + cdata(description.strip()) + "</description>")
    change_notes = root.findtext("change-notes")
    if change_notes and change_notes.strip():
        lines.append("    <change-notes>" + cdata(change_notes.strip()) + "</change-notes>")
    lines += ["  </plugin>", "</plugins>", ""]
    text = "\n".join(lines)
    ET.fromstring(text.encode("utf-8"))  # fails here, not in the IDE, if the result is not well-formed
    with open(out_path, "w", encoding="utf-8", newline="\n") as out:
        out.write(text)
    print("updatePlugins.xml: " + plugin_id + " " + version + " (since-build " + str(since) + ") -> " + url)


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    main(*sys.argv[1:])
