"""Tiny RCON client for the test server: python3 rcon.py "cmd 1" "cmd 2" ...
Reads RCON_HOST (127.0.0.1), RCON_PORT (25598) and RCON_PASSWORD (testonly) from the environment."""
import os, socket, struct, sys

HOST = os.environ.get("RCON_HOST", "127.0.0.1")
PORT = int(os.environ.get("RCON_PORT", "25598"))
PASSWORD = os.environ.get("RCON_PASSWORD", "testonly")

def pkt(i, t, b):
    b = b.encode() + b"\x00\x00"
    return struct.pack("<iii", len(b) + 8, i, t) + b

s = socket.create_connection((HOST, PORT), timeout=60)

def rd():
    n = struct.unpack("<i", s.recv(4, socket.MSG_WAITALL))[0]
    d = s.recv(n, socket.MSG_WAITALL)
    return struct.unpack("<ii", d[:8]), d[8:-2].decode(errors="replace")

s.send(pkt(1, 3, PASSWORD))
if rd()[0][0] == -1:
    sys.exit("RCON login refused")
for c in sys.argv[1:]:
    s.send(pkt(2, 2, c))
    print(">", c)
    print(rd()[1])
