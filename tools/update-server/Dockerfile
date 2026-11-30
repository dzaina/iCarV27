FROM python:3.12-alpine

# Та же вложенность, что в репозитории: catalog.py ищет samples на два уровня выше.
WORKDIR /opt/icar/tools/update-server

COPY server.py catalog.py telemetry_view.py ./

EXPOSE 8765

CMD ["python3", "-u", "server.py"]
