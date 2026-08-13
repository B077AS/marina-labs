/**
 * Main JavaScript
 * Handles interactive elements and smooth scrolling
 */

document.addEventListener('DOMContentLoaded', function() {
    // Smooth scrolling for anchor links
    initSmoothScroll();

    // Mobile menu toggle
    initMobileMenu();

    // Add scroll effect to navbar
    initNavbarScroll();

    // Initialize upload area (if present)
    initUploadArea();

    // Initialize custom dropdowns
    initCustomDropdowns();

    // User Dropdown Menu
    initUserDropdown();
});

/**
 * Smooth scrolling for anchor links
 */
function initSmoothScroll() {
    document.querySelectorAll('a[href^="#"]').forEach(anchor => {
        anchor.addEventListener('click', function(e) {
            const href = this.getAttribute('href');

            // Skip if it's just "#"
            if (href === '#') return;

            e.preventDefault();

            const targetId = href.substring(1);
            const targetElement = document.getElementById(targetId);

            if (targetElement) {
                const navbarHeight = document.querySelector('.navbar')?.offsetHeight || 0;
                const targetPosition = targetElement.offsetTop - navbarHeight - 20;

                window.scrollTo({
                    top: targetPosition,
                    behavior: 'smooth'
                });
            }
        });
    });
}

/**
 * Mobile menu - opens the off-canvas sidebar (#navbarMobileSidebar) with a
 * backdrop, mirroring the docs page's sidebar toggle (see docs.js).
 */
function initMobileMenu() {
    const toggle = document.getElementById('mobileMenuToggle');
    const sidebar = document.getElementById('navbarMobileSidebar');
    const backdrop = document.getElementById('navbarMobileBackdrop');
    const closeBtn = document.getElementById('navbarMobileSidebarClose');

    if (!toggle || !sidebar || !backdrop) return;

    function close() {
        sidebar.classList.remove('open');
        backdrop.classList.remove('show');
        toggle.setAttribute('aria-expanded', 'false');
    }

    function open() {
        sidebar.classList.add('open');
        backdrop.classList.add('show');
        toggle.setAttribute('aria-expanded', 'true');
    }

    toggle.addEventListener('click', function(e) {
        e.stopPropagation();
        sidebar.classList.contains('open') ? close() : open();
    });

    closeBtn?.addEventListener('click', close);
    backdrop.addEventListener('click', close);

    sidebar.querySelectorAll('a').forEach(function(link) {
        link.addEventListener('click', close);
    });

    window.addEventListener('resize', function() {
        if (window.innerWidth > 968) close();
    });

    // Exposed so inline handlers (e.g. the Settings link, which also opens
    // the Settings modal) can close the sidebar first.
    window.closeMobileSidebar = close;
}

/**
 * Add shadow to navbar on scroll
 */
function initNavbarScroll() {
    const navbar = document.querySelector('.navbar');

    if (!navbar) return;

    window.addEventListener('scroll', function() {
        if (window.scrollY > 10) {
            navbar.style.boxShadow = 'var(--shadow-md)';
        } else {
            navbar.style.boxShadow = 'none';
        }
    });
}

/**
 * Initialize upload area functionality
 */
function initUploadArea() {
    const uploadArea = document.querySelector('.upload-area');

    if (!uploadArea) return;

    // Prevent default drag behaviors
    ['dragenter', 'dragover', 'dragleave', 'drop'].forEach(eventName => {
        uploadArea.addEventListener(eventName, preventDefaults, false);
        document.body.addEventListener(eventName, preventDefaults, false);
    });

    // Highlight upload area on drag
    ['dragenter', 'dragover'].forEach(eventName => {
        uploadArea.addEventListener(eventName, highlight, false);
    });

    ['dragleave', 'drop'].forEach(eventName => {
        uploadArea.addEventListener(eventName, unhighlight, false);
    });

    // Handle dropped files
    uploadArea.addEventListener('drop', handleDrop, false);

    // Handle click to browse
    uploadArea.addEventListener('click', function() {
        console.log('Upload area clicked - file browser would open here');
        // In a full implementation, you would trigger file input
    });
}

function preventDefaults(e) {
    e.preventDefault();
    e.stopPropagation();
}

function highlight(e) {
    e.currentTarget.classList.add('highlight');
    e.currentTarget.style.borderColor = 'var(--accent-color)';
    e.currentTarget.style.background = 'var(--accent-light)';
}

function unhighlight(e) {
    e.currentTarget.classList.remove('highlight');
    e.currentTarget.style.borderColor = '';
    e.currentTarget.style.background = '';
}

function handleDrop(e) {
    const dt = e.dataTransfer;
    const files = dt.files;

    console.log('Files dropped:', files.length);
    // In a full implementation, you would handle file upload here

    if (files.length > 0) {
        const file = files[0];

        // Check if it's an XML file
        if (file.name.endsWith('.xml')) {
            console.log('Valid XML file:', file.name);
            // Show success message or process file
        } else {
            console.log('Invalid file type. Please upload an XML file.');
            // Show error message
        }
    }
}

/**
 * Initialize custom dropdowns (replaces native select elements)
 */
function initCustomDropdowns() {
    const selects = document.querySelectorAll('.filter-select');

    selects.forEach(select => {
        createCustomDropdown(select);
    });

    // Close dropdowns when clicking outside
    document.addEventListener('click', function(e) {
        if (!e.target.closest('.custom-select')) {
            document.querySelectorAll('.custom-select.active').forEach(dropdown => {
                dropdown.classList.remove('active');
            });
        }
    });

    // Close dropdowns on escape key
    document.addEventListener('keydown', function(e) {
        if (e.key === 'Escape') {
            document.querySelectorAll('.custom-select.active').forEach(dropdown => {
                dropdown.classList.remove('active');
            });
        }
    });
}

/**
 * Create custom dropdown from native select
 */
function createCustomDropdown(select) {
    // Create wrapper
    const wrapper = document.createElement('div');
    wrapper.className = 'custom-select';

    // Get current selected option text
    const selectedOption = select.options[select.selectedIndex];
    const selectedText = selectedOption ? selectedOption.text : 'Select...';

    // Create trigger button
    const trigger = document.createElement('div');
    trigger.className = 'custom-select-trigger';
    trigger.setAttribute('tabindex', '0');
    trigger.innerHTML = `
        <span class="custom-select-text">${selectedText}</span>
        <svg class="custom-select-arrow" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg">
            <path d="M4 6L8 10L12 6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
    `;

    // Create dropdown
    const dropdown = document.createElement('div');
    dropdown.className = 'custom-select-dropdown';

    // Create options
    Array.from(select.options).forEach((option, index) => {
        const optionEl = document.createElement('div');
        optionEl.className = 'custom-select-option';
        optionEl.textContent = option.text;
        optionEl.setAttribute('data-value', option.value);
        optionEl.setAttribute('data-index', index);

        if (option.selected) {
            optionEl.classList.add('selected');
        }

        // Option click handler
        optionEl.addEventListener('click', function(e) {
            e.stopPropagation();

            // Update native select
            select.selectedIndex = index;

            // Trigger change event on native select
            const event = new Event('change', { bubbles: true });
            select.dispatchEvent(event);

            // Update UI
            dropdown.querySelectorAll('.custom-select-option').forEach(opt => {
                opt.classList.remove('selected');
            });
            optionEl.classList.add('selected');

            trigger.querySelector('.custom-select-text').textContent = option.text;

            // Close dropdown
            wrapper.classList.remove('active');
        });

        dropdown.appendChild(optionEl);
    });

    // Toggle dropdown
    trigger.addEventListener('click', function(e) {
        e.stopPropagation();

        // Close other dropdowns
        document.querySelectorAll('.custom-select.active').forEach(otherDropdown => {
            if (otherDropdown !== wrapper) {
                otherDropdown.classList.remove('active');
            }
        });

        // Toggle this dropdown
        wrapper.classList.toggle('active');
    });

    // Keyboard navigation
    trigger.addEventListener('keydown', function(e) {
        if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            wrapper.classList.toggle('active');
        }
    });

    // Assemble custom dropdown
    wrapper.appendChild(trigger);
    wrapper.appendChild(dropdown);

    // Replace native select with custom dropdown
    select.parentNode.insertBefore(wrapper, select);
}

/**
 * User Dropdown Menu
 */
function initUserDropdown() {
    const userMenuButton = document.getElementById('userMenuButton');
    const userDropdownMenu = document.getElementById('userDropdownMenu');

    if (userMenuButton && userDropdownMenu) {
        userMenuButton.addEventListener('click', function(e) {
            e.stopPropagation();
            userDropdownMenu.classList.toggle('show');
        });

        // Close dropdown when clicking outside
        document.addEventListener('click', function(e) {
            if (!userMenuButton.contains(e.target) && !userDropdownMenu.contains(e.target)) {
                userDropdownMenu.classList.remove('show');
            }
        });
    }
}

/**
 * Utility: Add animation on scroll
 */
function animateOnScroll() {
    const elements = document.querySelectorAll('.feature-card, .pricing-card');

    const observer = new IntersectionObserver((entries) => {
        entries.forEach(entry => {
            if (entry.isIntersecting) {
                entry.target.classList.add('animate-fade-in');
            }
        });
    }, {
        threshold: 0.1
    });

    elements.forEach(element => {
        observer.observe(element);
    });
}

// Initialize scroll animations
animateOnScroll();