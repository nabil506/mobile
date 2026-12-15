<?php

namespace app\core;

use app\config\Helper;
use Throwable;

/**
 * Router sederhana untuk mendaftarkan endpoint HTTP dan meneruskannya ke controller.
 */
class Route
{
    private static $routes = [];

    /**
     * Mendaftarkan route untuk HTTP method GET.
     */
    public static function get($path, $controller, $function, $perluApiKey = true)
    {
        self::daftar('GET', $path, $controller, $function, $perluApiKey);
    }

    /**
     * Mendaftarkan route untuk HTTP method POST.
     */
    public static function post($path, $controller, $function, $perluApiKey = true)
    {
        self::daftar('POST', $path, $controller, $function, $perluApiKey);
    }

    /**
     * Mendaftarkan route untuk HTTP method PUT.
     */
    public static function put($path, $controller, $function, $perluApiKey = true)
    {
        self::daftar('PUT', $path, $controller, $function, $perluApiKey);
    }

    /**
     * Mendaftarkan route untuk HTTP method PATCH.
     */
    public static function patch($path, $controller, $function, $perluApiKey = true)
    {
        self::daftar('PATCH', $path, $controller, $function, $perluApiKey);
    }

    /**
     * Mendaftarkan route untuk HTTP method DELETE.
     */
    public static function delete($path, $controller, $function, $perluApiKey = true)
    {
        self::daftar('DELETE', $path, $controller, $function, $perluApiKey);
    }

    /**
     * Menyimpan definisi route ke daftar internal router.
     */
    private static function daftar($method, $path, $controller, $function, $perluApiKey)
    {
        self::$routes[] = [
            'method' => $method,
            'path' => $path,
            'controller' => $controller,
            'function' => $function,
            'auth' => $perluApiKey,
        ];
    }

    /**
     * Mencocokkan URI dan HTTP method request masuk, lalu menjalankan method controller terkait.
     */
    public static function run()
    {
        $uri = $_SERVER['REQUEST_URI'] ?? '/';
        $parseuri = parse_url($uri, PHP_URL_PATH) ?: '/';

        // Hapus awalan /backend jika server dijalankan dari folder root proyek
        if (strpos($parseuri, '/backend') === 0) {
            $parseuri = substr($parseuri, strlen('/backend'));
        }
        if ($parseuri === '' || $parseuri === '/index.php') {
            $parseuri = '/';
        }

        $requestmethod = $_SERVER['REQUEST_METHOD'] ?? 'GET';
        $foundpath = false;

        try {
            // Sajikan file gambar lampiran yang diunggah dengan validasi nama acak ketat
            if ($requestmethod === 'GET' && preg_match('#^/uploads/tasks/([a-f0-9]{32}\.(?:jpg|jpeg|png|webp))$#i', $parseuri, $matches)) {
                Helper::cekApiKey();
                $taskController = new \app\controllers\TaskController();
                $taskController->serveAttachmentFileByName($matches[1]);
                return;
            }

            // Sajikan file foto profil dengan validasi nama acak ketat
            if ($requestmethod === 'GET' && preg_match('#^/uploads/avatars/([a-f0-9]{32}\.(?:jpg|jpeg|png|webp))$#i', $parseuri, $matches)) {
                Helper::cekApiKey();
                $metaController = new \app\controllers\MetaController();
                $metaController->serveAvatarFileByName($matches[1]);
                return;
            }

            foreach (self::$routes as $route) {
                if ($route['path'] === $parseuri) {
                    $foundpath = true;

                    if ($route['method'] === $requestmethod) {
                        if ($route['auth']) {
                            Helper::cekApiKey();
                        }

                        $controller = $route['controller'];
                        $function = $route['function'];
                        $instanceController = new $controller();
                        $instanceController->$function();
                        return;
                    }
                }
            }

            if ($foundpath) {
                return Helper::error405();
            }

            return Helper::error404();
        } catch (Throwable $e) {
            error_log($e->getMessage());
            return Helper::error500();
        }
    }
}
