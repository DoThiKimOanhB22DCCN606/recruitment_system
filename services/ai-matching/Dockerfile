FROM python:3.11-slim

WORKDIR /app
COPY services/ai-matching/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir --index-url https://download.pytorch.org/whl/cpu torch && \
    pip install --no-cache-dir -r requirements.txt
COPY services/ai-matching/app.py services/ai-matching/cv_parser.py ./
COPY E9_biencoder_combined /models/E9_biencoder_combined
ENV MODEL_PATH=/models/E9_biencoder_combined
EXPOSE 8090
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8090"]
