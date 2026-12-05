#!/bin/bash
# Pierwszy start: odtwarza pelna baze do odzysku z kopii gbak
/opt/firebird/bin/gbak -rep -user SYSDBA /docker-entrypoint-initdb.d/crm.fbk /var/lib/firebird/data/crm.fdb
