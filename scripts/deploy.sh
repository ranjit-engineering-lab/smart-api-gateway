#!/bin/bash
set -e

echo "=== SmartAPI Gateway Deployment Script ==="

NAMESPACE="smart-gateway"
IMAGE_NAME="smart-api-gateway"
IMAGE_TAG="${1:-1.0.0}"

echo "Building application..."
mvn clean package -DskipTests -q
echo "Build successful."

echo "Building Docker image: ${IMAGE_NAME}:${IMAGE_TAG}"
docker build -t ${IMAGE_NAME}:${IMAGE_TAG} .
echo "Docker image built."

echo "Applying Kubernetes manifests..."
kubectl apply -f k8s/00-namespace-configmap.yaml
kubectl apply -f k8s/01-secrets.yaml
kubectl apply -f k8s/02-redis.yaml
kubectl apply -f k8s/03-gateway-deployment.yaml
kubectl apply -f k8s/04-ingress-hpa.yaml

echo "Waiting for deployments to be ready..."
kubectl rollout status deployment/redis -n ${NAMESPACE} --timeout=120s
kubectl rollout status deployment/smart-api-gateway -n ${NAMESPACE} --timeout=180s

echo ""
echo "=== Deployment Complete ==="
echo "Gateway URL: http://$(kubectl get ingress gateway-ingress -n ${NAMESPACE} -o jsonpath='{.spec.rules[0].host}')"
echo "Swagger UI:  http://localhost:8080/swagger-ui.html (port-forward)"
echo ""
echo "To access locally:"
echo "  kubectl port-forward svc/smart-api-gateway-service 8080:80 -n ${NAMESPACE}"
