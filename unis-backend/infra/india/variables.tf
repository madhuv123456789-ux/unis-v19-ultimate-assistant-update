variable "project_id" {
  description = "Existing Google Cloud project ID with billing enabled."
  type        = string
}

variable "region" {
  description = "Mumbai Google Cloud region."
  type        = string
  default     = "asia-south1"
}

variable "zone" {
  description = "Compute zone in Mumbai."
  type        = string
  default     = "asia-south1-a"
}

variable "cloudflare_account_id" {
  description = "Cloudflare account ID that owns unis-assistant.in."
  type        = string
}

variable "cloudflare_zone_id" {
  description = "Cloudflare zone ID for unis-assistant.in."
  type        = string
}

variable "public_hostname" {
  description = "Existing production hostname. DNS is deliberately not changed by this stack."
  type        = string
  default     = "unis.unis-assistant.in"
}

variable "validation_hostname" {
  description = "Separate hostname used to validate the India origin before cutover."
  type        = string
  default     = "unis-india-check.unis-assistant.in"
}

variable "backend_public_hostname" {
  description = "Hostname used by the backend when constructing absolute image-proxy URLs."
  type        = string
  default     = "unis-india-check.unis-assistant.in"
}

variable "backend_secret_id" {
  description = "Secret Manager secret name containing the existing BACKEND_TOKEN."
  type        = string
  default     = "unis-backend-token"
}

variable "workers_ai_token_secret_id" {
  description = "Secret Manager secret name containing the Cloudflare Workers AI API token."
  type        = string
  default     = "unis-cloudflare-ai-token"
}

variable "workers_ai_account_id" {
  description = "Cloudflare account ID used by the Workers AI provider."
  type        = string
}

variable "workers_ai_model" {
  description = "Cloudflare Workers AI model."
  type        = string
  default     = "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
}

variable "backend_image_tag" {
  description = "Immutable or explicitly promoted container image tag in Artifact Registry."
  type        = string
  default     = "india-staging"
}

variable "machine_type" {
  description = "Compute Engine machine type for the backend origin."
  type        = string
  default     = "e2-small"
}

variable "boot_disk_size_gb" {
  description = "Persistent boot disk size."
  type        = number
  default     = 30
}
