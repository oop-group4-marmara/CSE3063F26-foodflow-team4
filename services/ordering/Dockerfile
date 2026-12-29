FROM python:3.12-slim

ENV PYTHONUNBUFFERED=1
ENV PYTHONDONTWRITEBYTECODE=1

WORKDIR /app

COPY pyproject.toml requirements.txt ./
COPY services/catalog ./services/catalog
COPY services/ordering ./services/ordering
COPY services/delivery ./services/delivery
COPY client ./client
COPY data ./data
COPY docs/schema.sql ./docs/schema.sql

RUN pip install --no-cache-dir -e .

EXPOSE 8002

CMD ["python", "-m", "uvicorn", "foodflow_ordering.main:app", \
     "--app-dir", "/app/services/ordering", "--host", "0.0.0.0", "--port", "8002"]