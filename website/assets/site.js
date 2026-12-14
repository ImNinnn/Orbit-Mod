// Mobile menu toggle. The site works without JavaScript; this only opens and closes the menu on small screens.
const toggle = document.querySelector(".nav-toggle");
const nav = document.getElementById("nav");
if (toggle && nav) {
	toggle.addEventListener("click", () => {
		const open = nav.classList.toggle("open");
		toggle.setAttribute("aria-expanded", String(open));
	});
	nav.addEventListener("click", (event) => {
		if (event.target instanceof HTMLAnchorElement) {
			nav.classList.remove("open");
			toggle.setAttribute("aria-expanded", "false");
		}
	});
}

// Download buttons: the newest Orbit release for each Minecraft version, from Orbit Cloud. The links in the page
// already point at a release, so they work without this (or if Orbit Cloud can't be reached).
const downloads = document.querySelectorAll("[data-target]");
if (downloads.length) {
	fetch("https://api.orbitcosmetics.dev/v1/mod/update?target=26.3&version=0.0.0")
		.then((response) => (response.ok ? response.json() : null))
		.then((body) => {
			const version = body && body.update && body.update.version;
			if (!version || !/^[0-9]+(\.[0-9]+)*$/.test(version)) {
				return;
			}
			downloads.forEach((link) => {
				link.href = `https://api.orbitcosmetics.dev/v1/mod/releases/${version}/${link.dataset.target}`;
			});
			document.querySelectorAll("[data-latest]").forEach((label) => {
				label.textContent = `Orbit ${version}`;
			});
		})
		.catch(() => {});
}

// Other projects: Gravity Studios' projects, from the catalogue (Orbit itself left out), with their icons. The cards in
// the page are shown without this.
const projects = document.querySelector("[data-projects]");
if (projects) {
	fetch("https://api.orbitcosmetics.dev/v1/catalog/search?limit=24&index=downloads")
		.then((response) => (response.ok ? response.json() : null))
		.then((body) => {
			const hits = body && Array.isArray(body.hits) ? body.hits.filter((hit) => hit.slug !== "orbit" && hit.slug !== "orbit-store") : [];
			if (!hits.length) {
				return;
			}
			projects.replaceChildren(...hits.map((hit) => {
				const card = document.createElement("a");
				card.className = "card project";
				card.href = `https://catalog.orbitcosmetics.dev/#/project/${encodeURIComponent(hit.slug)}`;
				const title = document.createElement("h3");
				if (typeof hit.icon_url === "string" && hit.icon_url.startsWith("https://")) {
					const icon = document.createElement("img");
					icon.className = "project-icon";
					icon.src = hit.icon_url;
					icon.alt = "";
					icon.width = 40;
					icon.height = 40;
					icon.loading = "lazy";
					title.append(icon);
				}
				title.append(String(hit.title || hit.slug));
				const text = document.createElement("p");
				text.textContent = String(hit.description || "");
				card.append(title, text);
				return card;
			}));
		})
		.catch(() => {});
}
