output "region" {
  description = "Region hosting the staged origin."
  value       = var.region
}

output "validation_url" {
  description = "Staging URL for verifying the India origin before production cutover."
  value       = "https://${var.validation_hostname}"
}

output "production_hostname" {
  description = "Production hostname routed by the tunnel after an explicit DNS cutover."
  value       = var.public_hostname
}

output "cloudflare_tunnel_id" {
  description = "Cloudflare Tunnel UUID for the India origin."
  value       = cloudflare_zero_trust_tunnel_cloudflared.india.id
}

output "cloudflare_tunnel_dns_target" {
  description = "CNAME target to use when cutting over the production DNS record."
  value       = local.tunnel_target
}

output "backend_instance_name" {
  description = "Compute Engine instance hosting the origin."
  value       = google_compute_instance.backend.name
}
