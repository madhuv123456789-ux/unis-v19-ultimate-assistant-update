locals {
  service_name        = "unis-backend-india"
  artifact_repository = "unis-backend"
  tunnel_name         = "unis-assistant-india"
  tunnel_secret_id    = "unis-india-cloudflared-tunnel-token"
  image               = "${var.region}-docker.pkg.dev/${var.project_id}/${local.artifact_repository}/backend:${var.backend_image_tag}"
  tunnel_target       = "${cloudflare_zero_trust_tunnel_cloudflared.india.id}.cfargotunnel.com"
}

resource "google_project_service" "required" {
  for_each = toset([
    "artifactregistry.googleapis.com",
    "cloudbuild.googleapis.com",
    "compute.googleapis.com",
    "iam.googleapis.com",
    "secretmanager.googleapis.com",
  ])

  project            = var.project_id
  service            = each.value
  disable_on_destroy = false
}

resource "google_artifact_registry_repository" "backend" {
  project       = var.project_id
  location      = var.region
  repository_id = local.artifact_repository
  description   = "UNIS backend container images for the India origin."
  format        = "DOCKER"

  depends_on = [google_project_service.required]
}

resource "google_secret_manager_secret" "backend_token" {
  project   = var.project_id
  secret_id = var.backend_secret_id

  replication {
    auto {}
  }

  depends_on = [google_project_service.required]
}

resource "google_secret_manager_secret" "workers_ai_token" {
  project   = var.project_id
  secret_id = var.workers_ai_token_secret_id

  replication {
    auto {}
  }

  depends_on = [google_project_service.required]
}

resource "google_secret_manager_secret" "tunnel_token" {
  project   = var.project_id
  secret_id = local.tunnel_secret_id

  replication {
    auto {}
  }

  depends_on = [google_project_service.required]
}

resource "random_id" "tunnel_secret" {
  byte_length = 32
}

resource "cloudflare_zero_trust_tunnel_cloudflared" "india" {
  account_id    = var.cloudflare_account_id
  name          = local.tunnel_name
  config_src    = "cloudflare"
  tunnel_secret = random_id.tunnel_secret.b64_std
}

resource "cloudflare_zero_trust_tunnel_cloudflared_config" "india" {
  account_id = var.cloudflare_account_id
  tunnel_id  = cloudflare_zero_trust_tunnel_cloudflared.india.id

  config = {
    ingress = [
      {
        hostname = var.validation_hostname
        service  = "http://localhost:8080"
      },
      {
        hostname = var.public_hostname
        service  = "http://localhost:8080"
      },
      {
        service = "http_status:404"
      },
    ]
  }
}

data "cloudflare_zero_trust_tunnel_cloudflared_token" "india" {
  account_id = var.cloudflare_account_id
  tunnel_id  = cloudflare_zero_trust_tunnel_cloudflared.india.id
}

resource "google_secret_manager_secret_version" "tunnel_token" {
  secret      = google_secret_manager_secret.tunnel_token.id
  secret_data = data.cloudflare_zero_trust_tunnel_cloudflared_token.india.token
}

resource "cloudflare_dns_record" "validation" {
  zone_id = var.cloudflare_zone_id
  name    = var.validation_hostname
  type    = "CNAME"
  content = local.tunnel_target
  proxied = true
  ttl     = 1
  comment = "Staged UNIS India origin; production hostname is not cut over."
}

resource "google_compute_network" "backend" {
  project                 = var.project_id
  name                    = "unis-backend-india"
  auto_create_subnetworks = false
  routing_mode            = "REGIONAL"

  depends_on = [google_project_service.required]
}

resource "google_compute_subnetwork" "backend" {
  project                  = var.project_id
  name                     = "unis-backend-india"
  region                   = var.region
  network                  = google_compute_network.backend.id
  ip_cidr_range            = "10.42.0.0/24"
  private_ip_google_access = true
}

resource "google_compute_disk" "backend_data" {
  project = var.project_id
  name    = "unis-backend-india-data"
  zone    = var.zone
  type    = "pd-balanced"
  size    = 20

  lifecycle {
    prevent_destroy = true
  }
}

resource "google_compute_firewall" "iap_ssh" {
  project   = var.project_id
  name      = "unis-backend-india-iap-ssh"
  network   = google_compute_network.backend.name
  direction = "INGRESS"
  priority  = 1000
  target_tags = [
    local.service_name,
  ]

  source_ranges = ["35.235.240.0/20"]

  allow {
    protocol = "tcp"
    ports    = ["22"]
  }
}

resource "google_service_account" "backend" {
  project      = var.project_id
  account_id   = "unis-backend-india"
  display_name = "UNIS India backend origin"

  depends_on = [google_project_service.required]
}

resource "google_project_iam_member" "artifact_reader" {
  project = var.project_id
  role    = "roles/artifactregistry.reader"
  member  = "serviceAccount:${google_service_account.backend.email}"
}

resource "google_secret_manager_secret_iam_member" "backend_token" {
  project   = var.project_id
  secret_id = google_secret_manager_secret.backend_token.id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.backend.email}"
}

resource "google_secret_manager_secret_iam_member" "workers_ai_token" {
  project   = var.project_id
  secret_id = google_secret_manager_secret.workers_ai_token.id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.backend.email}"
}

resource "google_secret_manager_secret_iam_member" "tunnel_token" {
  project   = var.project_id
  secret_id = google_secret_manager_secret.tunnel_token.id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.backend.email}"
}

resource "google_compute_instance" "backend" {
  project                   = var.project_id
  name                      = local.service_name
  zone                      = var.zone
  machine_type              = var.machine_type
  allow_stopping_for_update = true
  tags                      = [local.service_name]

  boot_disk {
    initialize_params {
      image = "debian-cloud/debian-12"
      size  = var.boot_disk_size_gb
      type  = "pd-balanced"
    }
  }

  attached_disk {
    source      = google_compute_disk.backend_data.id
    device_name = "unis-data"
  }

  network_interface {
    subnetwork = google_compute_subnetwork.backend.id

    access_config {
      network_tier = "PREMIUM"
    }
  }

  service_account {
    email  = google_service_account.backend.email
    scopes = ["cloud-platform"]
  }

  metadata = {
    enable-oslogin = "TRUE"
  }

  metadata_startup_script = templatefile("${path.module}/startup.sh.tftpl", {
    project_id            = var.project_id
    region                = var.region
    image                 = local.image
    backend_secret_id     = google_secret_manager_secret.backend_token.secret_id
    workers_ai_secret_id  = google_secret_manager_secret.workers_ai_token.secret_id
    tunnel_secret_id      = google_secret_manager_secret.tunnel_token.secret_id
    workers_ai_account_id = var.workers_ai_account_id
    workers_ai_model      = var.workers_ai_model
    public_base_url       = "https://${var.backend_public_hostname}"
    public_hostname       = var.public_hostname
    validation_hostname   = var.validation_hostname
    data_disk_device      = "unis-data"
  })

  depends_on = [
    google_project_iam_member.artifact_reader,
    google_secret_manager_secret_iam_member.backend_token,
    google_secret_manager_secret_iam_member.workers_ai_token,
    google_secret_manager_secret_iam_member.tunnel_token,
    google_secret_manager_secret_version.tunnel_token,
    cloudflare_zero_trust_tunnel_cloudflared_config.india,
    google_project_service.required,
  ]
}
