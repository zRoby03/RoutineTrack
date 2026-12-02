# Entry point WSGI alla radice: riesporta la stessa istanza Flask, senza duplicarne endpoint o schema.
from backend_tidb.app import app as app
